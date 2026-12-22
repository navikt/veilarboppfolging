package no.nav.veilarboppfolging.client;

import com.github.tomakehurst.wiremock.junit.WireMockRule;
import no.nav.common.types.identer.Fnr;
import no.nav.veilarboppfolging.client.veilarbarena.*;
import no.nav.veilarboppfolging.service.AuthService;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static no.nav.common.json.JsonUtils.toJson;
import static no.nav.common.rest.client.RestUtils.MEDIA_TYPE_JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.CONTENT_TYPE;

public class VeilarbarenaClientImplTest {

    private static final Fnr MOCK_FNR = Fnr.of("1234");
    String apiScope = "api://local.pto.veilarbarena/.default";

    private final AuthService authServiceMock = mock(AuthService.class);

    @Rule
    public WireMockRule wireMockRule = new WireMockRule(0);

    @Before
    public void setup() {
        when(authServiceMock.getMachineTokenForTjeneste(anyString())).thenReturn("token here");
        System.setProperty("NAIS_CLUSTER_NAME", "dev-fss");
    }

    @Test
    public void registrer_ikke_arbeidssoker__skal_returnere_ok_om_alt_gaar_bra() {
        String apiUrl = "http://localhost:" + wireMockRule.port();
        VeilarbarenaClientImpl veilarbarenaClient = new VeilarbarenaClientImpl(apiUrl, apiScope, authServiceMock);

        RegistrerIkkeArbeidssokerDto registrerIkkeArbeidsokerRespons = new RegistrerIkkeArbeidssokerDto(
                "Ny bruker ble registrert ok som IARBS",
                ArenaRegistreringResultat.OK_REGISTRERT_I_ARENA);
        givenThat(post(urlEqualTo("/veilarbarena/api/v2/arena/registrer-i-arena")).withRequestBody(equalToJson("{\"fnr\":\""+MOCK_FNR+"\"}"))
                .willReturn(aResponse().withStatus(200).withBody(toJson(registrerIkkeArbeidsokerRespons))));

        RegistrerIArenaResult foreventetResponse = veilarbarenaClient.registrerIkkeArbeidsoker(MOCK_FNR);
        assertThat(foreventetResponse).isInstanceOf(RegistrerIArenaSuccess.class);
        var forventetDto = ((RegistrerIArenaSuccess) foreventetResponse).getArenaResultat();
        assertThat(forventetDto).isEqualTo(registrerIkkeArbeidsokerRespons);
    }

    @Test
    public void registrer_ikke_arbeidssoker_skal_returnere_dto__dersom_person_ikke_aktivert() {
        String apiUrl = "http://localhost:" + wireMockRule.port();
        VeilarbarenaClientImpl veilarbarenaClient = new VeilarbarenaClientImpl(apiUrl, apiScope, authServiceMock);

        var registrerIkkeArbeidsokerRespons = new RegistrerIkkeArbeidssokerDto(
                "Eksisterende bruker er ikke oppdatert da bruker kan reaktiveres forenklet som arbeidssøker", ArenaRegistreringResultat.KAN_REAKTIVERES_FORENKLET);
        givenThat(post(urlEqualTo("/veilarbarena/api/v2/arena/registrer-i-arena"))
                .withRequestBody(equalToJson("{\"fnr\":\""+MOCK_FNR+"\"}"))
                .willReturn(aResponse().withStatus(422).withBody(toJson(registrerIkkeArbeidsokerRespons)))
        );

        var response = veilarbarenaClient.registrerIkkeArbeidsoker(MOCK_FNR);
        assertThat(response).isInstanceOf(RegistrerIArenaSuccess.class);
        assertThat( ((RegistrerIArenaSuccess) response).getArenaResultat()).isEqualTo(registrerIkkeArbeidsokerRespons);
    }

    @Test
    public void registrer_ikke_arbeidssoker_skal_feile_dersom_vi_kaller_feil_url() {
        String apiUrl = "http://localhost:" + wireMockRule.port();
        VeilarbarenaClientImpl veilarbarenaClient = new VeilarbarenaClientImpl(apiUrl, apiScope, authServiceMock);
        givenThat(post(urlEqualTo("/veilarbarena/api/v2/arena/registrer-i-arena"))
                .withRequestBody(equalToJson("{\"fnr\":\""+MOCK_FNR+"\"}"))
                .willReturn(aResponse().withStatus(404))
        );

        var resultat = veilarbarenaClient.registrerIkkeArbeidsoker(MOCK_FNR);

        assertInstanceOf(RegistrerIArenaError.class, resultat);
    }
}

