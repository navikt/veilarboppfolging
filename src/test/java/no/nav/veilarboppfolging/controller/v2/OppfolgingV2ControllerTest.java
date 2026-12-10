package no.nav.veilarboppfolging.controller.v2;

import no.nav.common.types.identer.Fnr;
import no.nav.veilarboppfolging.kandidatForUtmelding.KandidatForUtmeldingService;
import no.nav.veilarboppfolging.repository.entity.OppfolgingsperiodeEntity;
import no.nav.veilarboppfolging.service.AuthService;
import no.nav.veilarboppfolging.service.AvsluttOppfolgingService;
import no.nav.veilarboppfolging.service.OppfolgingService;

import no.nav.veilarboppfolging.utils.auth.AuthorizationInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import wiremock.org.eclipse.jetty.http.HttpStatus;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = OppfolgingV2Controller.class)
class OppfolgingV2ControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    AuthorizationInterceptor authorizationInterceptor;

    @MockitoBean
    private OppfolgingService oppfolgingService;

    @MockitoBean
    private AvsluttOppfolgingService avsluttOppfolgingService;

    @MockitoBean
    private KandidatForUtmeldingService kandidatForUtmeldingService;

    /*@Test
    void hentGJeldendeOppfolgingsPeriode_should_return_204_on_empty_result() throws Exception {
        when(authorizationInterceptor.preHandle(any(), any(), any())).thenReturn(true);
        Fnr fnr = Fnr.of("1234");
        when(oppfolgingService.hentGjeldendeOppfolgingsperiode(fnr)).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/v2/oppfolging/periode/gjeldende").queryParam("fnr", fnr.get()))
                .andExpect(status().is(HttpStatus.NO_CONTENT_204));
    }*/

    @Test
    void hentUnderOppfolgingMedFnr() throws Exception{
        Fnr fnr = Fnr.of("1234");
        when(oppfolgingService.erUnderOppfolging(fnr)).thenReturn(true);
        mockMvc.perform(get("/api/v2/oppfolging").queryParam("fnr", fnr.get()))
                .andExpect(status().is(HttpStatus.OK_200));
    }

    @Test
    void hentUnderOppfolgingUtenParams() throws Exception {
        when(authService.erEksternBruker()).thenReturn(true);
        when(authService.getInnloggetBrukerIdent()).thenReturn("1234");
        mockMvc.perform(get("/api/v2/oppfolging"))
                .andExpect(status().is(HttpStatus.OK_200));
    }



}