package no.nav.veilarboppfolging.controller.v3;

import no.nav.common.json.JsonUtils;
import no.nav.common.types.identer.Fnr;
import no.nav.poao_tilgang.client.Decision;
import no.nav.poao_tilgang.client.TilgangType;
import no.nav.veilarboppfolging.ForbiddenException;
import no.nav.veilarboppfolging.client.aoKontor.AoKontorClient;
import no.nav.veilarboppfolging.client.veilarbarena.ArenaRegistreringResultat;
import no.nav.veilarboppfolging.client.veilarbarena.RegistrerIArenaSuccess;
import no.nav.veilarboppfolging.client.veilarbarena.RegistrerIkkeArbeidssokerDto;
import no.nav.veilarboppfolging.controller.KontaktBrukerDto;
import no.nav.veilarboppfolging.controller.OppfolgingV3Controller;
import no.nav.veilarboppfolging.controller.response.VeilederTilgang;
import no.nav.veilarboppfolging.controller.v3.request.OppfolgingRequest;
import no.nav.veilarboppfolging.domain.AvslutningStatusData;
import no.nav.veilarboppfolging.oppfolgingsbruker.BrukerRegistrant;
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.ArenaOppfolgingService;
import no.nav.veilarboppfolging.oppfolgingsbruker.inngang.AktiverBrukerManueltService;
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.Avregistrering;
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KanAvsluttesInput;
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneAvsluttesResultat;
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.ManuellAvregistrering;
import no.nav.veilarboppfolging.repository.entity.OppfolgingsperiodeEntity;
import no.nav.veilarboppfolging.service.*;
import no.nav.veilarboppfolging.utils.auth.AuthorizationInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import wiremock.org.eclipse.jetty.http.HttpStatus;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static no.nav.veilarboppfolging.test.TestData.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = OppfolgingV3Controller.class)
class OppfolgingV3ControllerTest {
    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private AuthService authService;
    @MockitoBean
    AuthorizationInterceptor authorizationInterceptor;
    @MockitoBean
    private OppfolgingService oppfolgingService;
    @MockitoBean
    private ManuellStatusService manuellStatusService;
    @MockitoBean
    private KvpService kvpService;
    @MockitoBean
    private AktiverBrukerManueltService aktiverBrukerManueltService;
    @MockitoBean
    private ArenaOppfolgingService arenaOppfolgingService;
    @MockitoBean
    private KontaktBrukerService kontaktBrukerService;
    @MockitoBean
    private AvsluttOppfolgingService avsluttOppfolgingService;
    @MockitoBean
    private AoKontorClient aoKontorClient;

    @BeforeEach
    void setup() throws Exception {
        when(authorizationInterceptor.preHandle(any(), any(), any())).thenReturn(true);
    }

    @Test
    void hentUnderOppfolgingMedFnr_skal_returnere_underoppfolgingrespons() throws Exception {
        Fnr fnr = Fnr.of("1234");
        OppfolgingRequest oppfolgingRequest = new OppfolgingRequest(fnr);
        when(oppfolgingService.erUnderOppfolging(fnr)).thenReturn(true);

        String expectedJson = "{\"erUnderOppfolging\":true}";
        mockMvc.perform(post("/api/v3/hent-oppfolging")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtils.toJson(oppfolgingRequest))
                )
                .andExpect(status().is(HttpStatus.OK_200))
                .andExpect(content().json(expectedJson, true));
    }

    @Test
    void hentBrukerInfo_skal_returnere_bruker() throws Exception {
        when(authService.getInnloggetBrukerIdent()).thenReturn(TEST_NAV_IDENT.get());
        when(authService.erInternBruker()).thenReturn(true);
        when(authService.erEksternBruker()).thenReturn(false);

        String expectedJson = "{\"id\":\"Z112233\",\"erVeileder\":true,\"erBruker\":false}";
        mockMvc.perform(get("/api/v3/oppfolging/me"))
                .andExpect(content().json(expectedJson, true));
    }

    @Test
    void hentAvslutningStatus_skal_returnere_avslutningstatus() throws Exception {
        when(avsluttOppfolgingService.hentAvslutningstatusForManuellAvslutning(TEST_FNR)).thenReturn(
                new AvslutningStatusData(true, true, false, LocalDate.parse("2023-01-01"), false, false, false, false, false, false, false, List.of())
        );

        String expectedJson = "{\"kanAvslutte\":true,\"underOppfolging\":true,\"underKvp\":false,\"inaktiveringsDato\":\"2023-01-01\",\"erIserv\":false,\"harAktiveTiltaksdeltakelser\":false,\"erDeltakerIUngdomsprogrammet\":false,\"erArbeidssoeker\":false,\"harAap\":false,\"erSykmeldtUtenArbeidsgiver\":false,\"harUforetrygd\":false}";
        mockMvc.perform(post("/api/v3/oppfolging/hent-avslutning-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\"}")
                )
                .andDo((result -> {
                    result.getRequest();
                }))
                .andExpect(status().is(200))
                .andExpect(content().json(expectedJson, true));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 500})
    void avsluttEgenOppfolging_skal_bruke_tokenidentitet_og_valgfri_begrunnelse(int lengde) throws Exception {
        when(authService.getInnloggetBrukerIdent()).thenReturn(TEST_FNR.get());
        when(authService.getAktorIdOrThrow(TEST_FNR)).thenReturn(TEST_AKTOR_ID);
        var avregistrering = new ManuellAvregistrering(TEST_AKTOR_ID, new BrukerRegistrant(TEST_FNR), "");
        var input = new KanAvsluttesInput(true, false, false, false, false, false, false, false, false, false);
        when(avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(any()))
                .thenReturn(KunneAvsluttesResultat.Companion.kanAvsluttes(avregistrering, input));
        var begrunnelse = "a".repeat(lengde);
        var request = post("/api/v3/oppfolging/avslutt-egen-oppfolging");
        if (lengde > 0) {
            request.contentType(MediaType.APPLICATION_JSON)
                    .content("{\"begrunnelse\":\"" + begrunnelse + "\"}");
        }

        mockMvc.perform(request).andExpect(status().isNoContent());

        var captor = ArgumentCaptor.forClass(Avregistrering.class);
        verify(avsluttOppfolgingService).avsluttOppfolgingHvisKanAvsluttes(captor.capture());
        verify(authService).skalVereEksternBruker();
        assertInstanceOf(ManuellAvregistrering.class, captor.getValue());
        assertInstanceOf(BrukerRegistrant.class, captor.getValue().getAvsluttetAv());
        assertEquals(TEST_AKTOR_ID, captor.getValue().getAktorId());
        assertEquals(TEST_FNR.get(), captor.getValue().getAvsluttetAv().getIdent());
        assertEquals(begrunnelse, captor.getValue().getBegrunnelse());
    }

    @Test
    void avsluttEgenOppfolging_skal_returnere_regelbegrunnelse_ved_avslag() throws Exception {
        when(authService.getInnloggetBrukerIdent()).thenReturn(TEST_FNR.get());
        when(authService.getAktorIdOrThrow(TEST_FNR)).thenReturn(TEST_AKTOR_ID);
        var avregistrering = new ManuellAvregistrering(TEST_AKTOR_ID, new BrukerRegistrant(TEST_FNR), "");
        var input = new KanAvsluttesInput(true, false, false, false, false, true, false, false, false, false);
        when(avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(any()))
                .thenReturn(KunneAvsluttesResultat.Companion.kanAvsluttes(avregistrering, input));

        mockMvc.perform(post("/api/v3/oppfolging/avslutt-egen-oppfolging"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.begrunnelse").value("BRUKER_MOTTAR_ELLER_HAR_SOKT_OM_AAP"));
    }

    @Test
    void avsluttEgenOppfolging_skal_avvise_begrunnelse_over_500_tegn() throws Exception {
        mockMvc.perform(post("/api/v3/oppfolging/avslutt-egen-oppfolging")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"begrunnelse\":\"" + "a".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hentGjeldendeOppfolginsperiode_should_return_gjeldende() throws Exception {
        Fnr fnr = Fnr.of("1234");
        OppfolgingRequest oppfolgingRequest = new OppfolgingRequest(fnr);
        ZonedDateTime startDato = ZonedDateTime.of(2021, 8, 27, 13, 44, 26, 356299000, ZoneId.of("Europe/Paris"));
        UUID uuid = UUID.fromString("e3e7f94b-d08d-464b-bdf5-e219207e915f");
        OppfolgingsperiodeEntity gjeldendePeriode = new OppfolgingsperiodeEntity(
                uuid, "aktorId", "avsluttetAv", startDato, null, "begrunnelse", Collections.emptyList(), null,
                null, null, null
        );

        when(oppfolgingService.hentGjeldendeOppfolgingsperiode(fnr)).thenReturn(Optional.of(gjeldendePeriode));

        String expectedJson = "{\"uuid\":\"e3e7f94b-d08d-464b-bdf5-e219207e915f\",\"startDato\":\"2021-08-27T13:44:26.356299+02:00\",\"sluttDato\":null}";
        mockMvc.perform(post("/api/v3/oppfolging/hent-gjeldende-periode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtils.toJson(oppfolgingRequest))
                )
                .andExpect(content().json(expectedJson, true));
    }

    @Test
    void hentGJeldendeOppfolgingsPeriode_should_return_204_on_empty_result() throws Exception {
        Fnr fnr = Fnr.of("1234");
        OppfolgingRequest oppfolgingRequest = new OppfolgingRequest(fnr);

        when(oppfolgingService.hentGjeldendeOppfolgingsperiode(fnr)).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/v3/oppfolging/hent-gjeldende-periode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtils.toJson(oppfolgingRequest))
                )
                .andExpect(status().is(HttpStatus.NO_CONTENT_204));
    }

    @Test
    void hentOppfolgingsperioder_skal_returnere_oppfolgingsperioder() throws Exception {
        when(authService.getAktorIdOrThrow(TEST_FNR)).thenReturn(TEST_AKTOR_ID);
        when(oppfolgingService.hentOppfolgingsperioder(TEST_AKTOR_ID)).thenReturn(
                List.of(
                        new OppfolgingsperiodeEntity(
                                UUID.fromString("375faf4d-20b0-4a9d-bb44-a582de54fb58"),
                                TEST_AKTOR_ID.get(),
                                TEST_NAV_IDENT.get(),
                                ZonedDateTime.parse("2023-04-06T16:00:00+01:00[Europe/Oslo]"),
                                null,
                                "En begrunnelse",
                                Collections.emptyList(),
                                null,
                                null,
                                null,
                                null

                        ),
                        new OppfolgingsperiodeEntity(
                                UUID.fromString("76c69158-f1e8-4c53-897c-656583638a8d"),
                                TEST_AKTOR_ID.get(),
                                TEST_NAV_IDENT.get(),
                                ZonedDateTime.parse("2022-01-06T16:00:00+01:00[Europe/Oslo]"),
                                ZonedDateTime.parse("2022-06-06T16:00:00+01:00[Europe/Oslo]"),
                                "En begrunnelse",
                                Collections.emptyList(),
                                null,
                                null,
                                null,
                                null

                        )
                )
        );

        String expectedJson = "[{\"uuid\":\"375faf4d-20b0-4a9d-bb44-a582de54fb58\",\"aktorId\":\"11122233334445\",\"veileder\":\"Z112233\",\"startDato\":\"2023-04-06T17:00:00+02:00\",\"sluttDato\":null,\"begrunnelse\":\"En begrunnelse\",\"kvpPerioder\":[]},{\"uuid\":\"76c69158-f1e8-4c53-897c-656583638a8d\",\"aktorId\":\"11122233334445\",\"veileder\":\"Z112233\",\"startDato\":\"2022-01-06T16:00:00+01:00\",\"sluttDato\":\"2022-06-06T17:00:00+02:00\",\"begrunnelse\":\"En begrunnelse\",\"kvpPerioder\":[]}]";
        mockMvc.perform(post("/api/v3/oppfolging/hent-perioder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\"}")
                )
                .andExpect(status().is(200))
                .andExpect(content().json(expectedJson, true));
    }

    @Test
    void settTilManuell_skal_returnere_tom_respons() throws Exception {
        mockMvc.perform(post("/api/v3/oppfolging/settManuell")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\"}")
                )
                .andExpect(status().is(204));
    }

    @Test
    void settTilDigital_skal_returnere_tom_respons() throws Exception {
        when(authService.getInnloggetBrukerIdent()).thenReturn("12345678900");
        when(authService.erInternBruker()).thenReturn(true);
        when(authService.erEksternBruker()).thenReturn(false);

        mockMvc.perform(post("/api/v3/oppfolging/settDigital")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\"}")
                )
                .andExpect(status().is(204));
    }

    @Test
    void startKvp_skal_returnere_tom_respons() throws Exception {
        mockMvc.perform(post("/api/v3/oppfolging/startKvp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\"}")
                )
                .andExpect(status().is(204));
    }

    @Test
    void stoppKvp_skal_returnere_tom_respons() throws Exception {
        mockMvc.perform(post("/api/v3/oppfolging/stoppKvp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\"}")
                )
                .andExpect(status().is(204));
    }

    @Test
    void hentVeilederTilgang_skal_returnere_veiledertilgang() throws Exception {
        when(oppfolgingService.harVeilederTilgangTilBrukersEnhet(TEST_FNR)).thenReturn(new VeilederTilgang(true));

        String expectedJson = "{\"tilgangTilBrukersKontor\":true}";
        mockMvc.perform(post("/api/v3/oppfolging/hent-veilederTilgang")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\"}")
                )
                .andExpect(status().is(200))
                .andExpect(content().json(expectedJson));
    }

    @Test
    void harFlereAktorIderMedOppfolging_skal_returnere_true() throws Exception {
        when(authService.hentIdentForEksternEllerIntern(TEST_FNR)).thenReturn(TEST_FNR);
        when(oppfolgingService.hentHarFlereAktorIderMedOppfolging(TEST_FNR)).thenReturn(true);

        String expectedJson = "true";
        mockMvc.perform(post("/api/v3/oppfolging/harFlereAktorIderMedOppfolging")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fnr\":\"12345678900\"}")
        )
                .andExpect(status().is(200))
                .andExpect(content().string(expectedJson));
    }

    @Test
    void startOppfolgingsperiode_skal_ikke_returnere_tom_respons() throws Exception {
        when(authService.erInternBruker()).thenReturn(true);
        when(authService.evaluerNavAnsattTilgangTilBrukerUtenGeografiskTilgangskontroll(TEST_FNR, TilgangType.LESE)).thenReturn(Decision.Permit.INSTANCE);
        when(arenaOppfolgingService.registrerIkkeArbeidssoker(TEST_FNR))
                .thenReturn(new RegistrerIArenaSuccess(new RegistrerIkkeArbeidssokerDto("Ny bruker ble registrert ok som IARBS", ArenaRegistreringResultat.BRUKER_ALLEREDE_ARBS)));
        mockMvc.perform(post("/api/v3/oppfolging/startOppfolgingsperiode")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fnr\":\"12345678900\",\"henviserSystem\":\"AAP\"}")
        )
                .andExpect(content().string("{\"resultat\":\"Ny bruker ble registrert ok som IARBS\",\"kode\":\"BRUKER_ALLEREDE_ARBS\"}"))
                .andExpect(status().is(200));
    }

    @Test
    void startOppfolgingsperiode_skal_returnere_403_ved_manglende_tilgang() throws Exception {
        when(authService.erInternBruker()).thenReturn(true);
        when(authService.evaluerNavAnsattTilgangTilBrukerUtenGeografiskTilgangskontroll(TEST_FNR, TilgangType.LESE)).thenReturn(new Decision.Deny("melding", "nei"));
        mockMvc.perform(post("/api/v3/oppfolging/startOppfolgingsperiode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\",\"henviserSystem\":\"AAP\"}")
                )
                .andExpect(status().is(403));
    }

    @Test
    void startOppfolgingsperiode_skal_returnere_400_ved_manglende_fnr_hvis_intern_bruker() throws Exception {
        when(authService.erInternBruker()).thenReturn(true);
        when(arenaOppfolgingService.registrerIkkeArbeidssoker(TEST_FNR))
                .thenReturn(new RegistrerIArenaSuccess(new RegistrerIkkeArbeidssokerDto("Ny bruker ble registrert ok som IARBS", ArenaRegistreringResultat.BRUKER_ALLEREDE_ARBS)));
        mockMvc.perform(post("/api/v3/oppfolging/startOppfolgingsperiode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"henviserSystem\":\"AAP\"}")
                )
                .andExpect(status().is(400));
    }

    @Test
    void startOppfolgingsperiode_skal_fungere_for_eksterne_brukere() throws Exception {
        when(arenaOppfolgingService.registrerIkkeArbeidssoker(TEST_FNR))
                .thenReturn(new RegistrerIArenaSuccess(new RegistrerIkkeArbeidssokerDto("Ny bruker ble registrert ok som IARBS", ArenaRegistreringResultat.BRUKER_ALLEREDE_ARBS)));
        when(authService.erEksternBruker()).thenReturn(true);
        when(authService.hentInnloggetPersonIdent()).thenReturn("12345678900");
        mockMvc.perform(post("/api/v3/oppfolging/startOppfolgingsperiode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"henviserSystem\":\"AAP\"}")
                )
                .andExpect(content().string("{\"resultat\":\"Ny bruker ble registrert ok som IARBS\",\"kode\":\"BRUKER_ALLEREDE_ARBS\"}"))
                .andExpect(status().is(200));
    }

    @Test
    void startOppfolgingsperiode_skal_returnere_403_for_systembruker() throws Exception {
        when(authService.erEksternBruker()).thenReturn(false);
        doThrow(new ForbiddenException("Bruker er ikke intern")).when(authService).skalVereInternBruker();

        mockMvc.perform(post("/api/v3/oppfolging/startOppfolgingsperiode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"12345678900\",\"henviserSystem\":\"AAP\"}")
                )
                .andExpect(status().is(403));
    }

    @Test
    void bliKontaktet_skal_fungere_for_eksterne_brukere() throws Exception {
        when(kontaktBrukerService.opprettOppgave(TEST_FNR))
                .thenReturn(new KontaktBrukerDto(LocalDate.of(2026, 4, 16)));
        when(authService.erEksternBruker()).thenReturn(true);
        when(authService.hentInnloggetPersonIdent()).thenReturn("12345678900");
        when(authService.harEksternBrukerTilgang(any(Fnr.class))).thenReturn(true);
        mockMvc.perform(post("/api/v3/oppfolging/bliKontaktet")
                        .contentType(MediaType.APPLICATION_JSON)
                )
                .andExpect(content().string("{\"frist\":\"2026-04-16\"}"))
                .andExpect(status().is(200));
    }

    @Test
    void bliKontaktet_skal_gi_403_naar_ekstern_bruker_mangler_tilgang() throws Exception {
        when(authService.erEksternBruker()).thenReturn(true);
        when(authService.hentInnloggetPersonIdent()).thenReturn("12345678900");
        when(authService.harEksternBrukerTilgang(any(Fnr.class))).thenReturn(false);
        mockMvc.perform(post("/api/v3/oppfolging/bliKontaktet")
                        .contentType(MediaType.APPLICATION_JSON)
                )
                .andExpect(status().is(403));
        verifyNoInteractions(kontaktBrukerService);
    }
}
