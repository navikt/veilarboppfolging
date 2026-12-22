package no.nav.veilarboppfolging.controller.v2;

import no.nav.common.client.aktoroppslag.AktorOppslagClient;
import no.nav.common.client.norg2.Enhet;
import no.nav.common.client.norg2.Norg2Client;
import no.nav.common.json.JsonUtils;
import no.nav.common.types.identer.AktorId;
import no.nav.common.types.identer.EnhetId;
import no.nav.common.types.identer.Fnr;
import no.nav.veilarboppfolging.controller.v2.request.ArenaOppfolgingRequest;
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.ArenaOppfolgingService;
import no.nav.veilarboppfolging.repository.ArbeidsoppfolgingskontorRepository;
import no.nav.veilarboppfolging.service.AuthService;
import no.nav.veilarboppfolging.test.TestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ArenaOppfolgingV2Controller.class)
public class VeilarbArenaOppfolgingsStatusV2ControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ArenaOppfolgingService arenaOppfolgingService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private Norg2Client norg2Client;

    @MockitoBean
    private AktorOppslagClient aktorOppslagClient;

    @MockitoBean
    private ArbeidsoppfolgingskontorRepository arbeidsoppfolgingskontorRepository;

    @Test
    public void getOppfolgingsstatus__should_check_authorization() throws Exception {
        Fnr fnr = Fnr.of("123456");
        ArenaOppfolgingRequest arenaOppfolgingRequest = new ArenaOppfolgingRequest(fnr);

        mockMvc.perform(post("/api/v2/person/hent-oppfolgingsstatus")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonUtils.toJson(arenaOppfolgingRequest)));

        verify(authService, times(1)).sjekkLesetilgangMedFnr(fnr);
    }

    @Test
    public void getOppfolgingsstatus__should_return_correct_data_and_status_code() throws Exception {
        when(arbeidsoppfolgingskontorRepository.hentEnhet(any(AktorId.class))).thenReturn(EnhetId.of("1234"));
        when(aktorOppslagClient.hentAktorId(any())).thenReturn(AktorId.of("12345678901"));
        when(norg2Client.hentEnhet(any())).thenReturn(new Enhet().setNavn("NAV Testheim").setEnhetId(1234));
        String json = TestUtils.readTestResourceFile("controller/arena-oppfolging/get-oppfolgingsstatus-response.json");

        mockMvc.perform(post("/api/v2/person/hent-oppfolgingsstatus")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fnr\":\"123456\"}"))
                .andExpect(status().is(200))
                .andExpect(content().json(json, true));
    }

}
