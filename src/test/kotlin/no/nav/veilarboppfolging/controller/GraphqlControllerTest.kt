package no.nav.veilarboppfolging.controller

import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertEquals
import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.Fnr
import no.nav.common.types.identer.NavIdent
import no.nav.poao_tilgang.client.Decision
import no.nav.poao_tilgang.client.TilgangType
import no.nav.pto_schema.enums.arena.Formidlingsgruppe
import no.nav.veilarboppfolging.IntegrationTest
import no.nav.veilarboppfolging.client.pdl.ForenkletFolkeregisterStatus
import no.nav.veilarboppfolging.client.pdl.FregStatusOgStatsborgerskap
import no.nav.veilarboppfolging.client.isoppfolgingstilfelle.OppfolgingstilfelleStatus
import no.nav.veilarboppfolging.controller.graphql.AdGruppeNavn
import no.nav.veilarboppfolging.controller.graphql.toISOString
import no.nav.veilarboppfolging.ident.randomAktorId
import no.nav.veilarboppfolging.ident.randomFnr
import no.nav.veilarboppfolging.kandidatForUtmelding.dto.KandidatForUtmeldingHendelseTypeDto
import no.nav.veilarboppfolging.kandidatForUtmelding.dto.KandidatForUtmeldingTagDto
import no.nav.veilarboppfolging.kandidatForUtmelding.dto.UtmeldingskandidatDto
import no.nav.veilarboppfolging.oppfolgingsbruker.inngang.KanStarteOppfolgingDto
import no.nav.veilarboppfolging.service.AuthService
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertNotNull
import org.junit.jupiter.api.assertNull
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.graphql.execution.DefaultExecutionGraphQlService
import org.springframework.graphql.execution.GraphQlSource
import org.springframework.graphql.test.tester.ExecutionGraphQlServiceTester
import org.springframework.graphql.test.tester.entity
import org.springframework.http.HttpStatusCode
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.client.RestClient

@ActiveProfiles("test")
class GraphqlControllerTest: IntegrationTest() {

    @Autowired
    private lateinit var graphQlSource: GraphQlSource

    private val service: DefaultExecutionGraphQlService by lazy {
        DefaultExecutionGraphQlService(graphQlSource)
    }
    private val tester: ExecutionGraphQlServiceTester by lazy {
        ExecutionGraphQlServiceTester.create(service)
    }

    val norskStatsborgerskap = listOf("NOR")

    fun defaultBruker(): Pair<Fnr, AktorId> {
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        mockSytemBrukerAuthOk(aktorId, fnr)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = false,
        ))
        return fnr to aktorId
    }

    private fun mockPoaoAdminInternBrukerAuth(veilederUuid: UUID, navIdent: NavIdent, aktorId: AktorId, fnr: Fnr) {
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr, navIdent, "admin")
    }

    @Test
    fun `graphql endepunkt skal finnes på veilarboppfolging api graphql`() {
        val apiUrl = "http://localhost:${port}/veilarboppfolging/api/graphql"
        val graphqlClient = RestClient.builder()
            .baseUrl(apiUrl)
            .defaultHeader("Content-Type", "application/json")
            .defaultHeader("Accept", "application/json")
            .defaultHeader("Nav-Call-Id", "test")
            .build()

        val pesos = '$'
        val fnrparam = "${pesos}fnr"

        val graphqlQuery = """
            query testHentOppfolgingsEnhet(${fnrparam}: String!) {
                gjeldendeOppfolgingsperiode(fnr: ${fnrparam}) {
                    id
                }
            }
        """.trimIndent().replace("\n", "")

        val status = graphqlClient.post()
            .uri(apiUrl)
            .body("""{
                "query": "$graphqlQuery",
                "variables": {
                    "fnr": "123123123"
                }
            }
            """.trimIndent().replace("\n", ""))
            .retrieve()
            .toBodilessEntity()
            .statusCode

        assertEquals(HttpStatusCode.valueOf(200), status, "Fikk $status på /graphql istedetfor 200")
//            .body(OppfolgingDto::class.java)
    }

    @Test
    fun `skal returnere oppfolgingsEnhet (for veiledere)`() {
        val (fnr, aktorId) = defaultBruker()
        val kontor = "7414"
        val kontorNavn = "Nav Graphql Kontor"
        val skjermet = false
        val veilederUuid = UUID.randomUUID()
        mockPdlGeografiskTilknytning(fnr, kontor)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangTilgangsAttributter(kontor, skjermet)
        mockNorgEnhetsNavn(kontor, kontorNavn)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("getEnhetQuery").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolgingsEnhet.enhet").matchesJson("""
            { "id": "${kontor}", "kilde": "NORG", "navn": "${kontorNavn}" }
        """.trimIndent())
    }

    @Test
    fun `skal returnere svar på alle spørringer med aktorId som param istedetfor fnr`() {
        val (fnr, aktorId) = defaultBruker()
        val kontor = "7414"
        val kontorNavn = "Nav Graphql Kontor"
        val skjermet = false
        val veilederUuid = UUID.randomUUID()
        mockPdlGeografiskTilknytning(fnr, kontor)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangTilgangsAttributter(kontor, skjermet)
        mockNorgEnhetsNavn(kontor, kontorNavn)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("altQuery").variable("fnr", aktorId.get()).execute()
        result.errors().verify()
    }

    @Test
    fun `skal returnere ukjent oppfolgingsenhet hvis enhet mangler i norg`() {
        val (fnr, aktorId) = defaultBruker()
        val kontor = "7414"
        val skjermet = false
        val veilederUuid = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPdlGeografiskTilknytning(fnr, kontor)
        mockPoaoTilgangTilgangsAttributter(kontor, skjermet)
       // mockNorgEnhetsNavn(kontor, kontorNavn)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("getEnhetQuery").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolgingsEnhet.enhet").matchesJson("""
            { "id": "${kontor}", "kilde": "NORG", "navn": "Ukjent enhet" }
        """.trimIndent())
    }

    @Test
    fun `skal returnere error på oppfolgingsEnhet når noe skjer`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangTilgangsAttributterFeiler()
        val expectedError = PoaoTilgangError(IllegalArgumentException("LOL"))

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("getEnhetQuery").variable("fnr", fnr.get()).execute()
        result.errors()
            .expect { it.message.equals(expectedError.message) }
            .expect { it.errorType.equals(expectedError.errorType) }
            .verify()
    }

    @Test
    fun `skal returnere erUnderOppfolging - true når bruker ER under oppfølging`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        setBrukerUnderOppfolging(aktorId, fnr)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("getUnderOppfolging").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "erUnderOppfolging": true }
        """.trimIndent())
    }

    @Test
    fun `skal returnere erUnderOppfolging - false når bruker ikke under oppfølging`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("getUnderOppfolging").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "erUnderOppfolging": false }
        """.trimIndent())
    }

    @Test
    fun `eksternbruker skal kunne hente kanAvslutteOppfolging uten fnr`() {
        val (fnr, aktorId) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId)
        mockTiltakshistorikk(fnr)
        mockUngdomsprogram(fnr)
        mockAap(fnr)

        val result = tester.document("{ oppfolging { kanAvslutteOppfolging } }").execute()

        result.errors().verify()
        result.path("oppfolging.kanAvslutteOppfolging").entity<Boolean>().isEqualTo(true)
    }

    @Test
    fun `kanAvslutteOppfolging skal vaere false ved aktive tiltaksdeltakelser`() {
        val (fnr, aktorId) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId)
        mockTiltakshistorikk(fnr, harAktiveDeltakelser = true)
        mockUngdomsprogram(fnr)
        mockAap(fnr)

        val result = tester.document("{ oppfolging { kanAvslutteOppfolging } }").execute()

        result.errors().verify()
        result.path("oppfolging.kanAvslutteOppfolging").entity<Boolean>().isEqualTo(false)
    }

    @Test
    fun `eksternbruker skal bare hente egen kanAvslutteOppfolging selv om annet fnr oppgis`() {
        val (fnr, aktorId) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId)
        mockTiltakshistorikk(fnr)
        mockUngdomsprogram(fnr)
        mockAap(fnr)

        val result = tester.document(
            """{ oppfolging(fnr: "${randomFnr().get()}") { kanAvslutteOppfolging } }"""
        ).execute()

        result.errors().verify()
        result.path("oppfolging.kanAvslutteOppfolging").entity<Boolean>().isEqualTo(true)
    }

    @Test
    fun `eksternbruker med nivaa 3 skal ikke kunne hente kanAvslutteOppfolging`() {
        val (fnr, _) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå3)

        val result = tester.document("{ oppfolging { kanAvslutteOppfolging } }").execute()

        result.errors().expect { it.path == "oppfolging.kanAvslutteOppfolging" }.verify()
        result.path("oppfolging.kanAvslutteOppfolging").valueIsNull()
        verifyNoInteractions(tiltakshistorikkClient, ungdomsprogramClient, aapClient)
    }

    @Test
    fun `skal returnere kanStarteOppfolging - JA når veileder har tilgang`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = false,
        ))
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("kanStarteOppfolging").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolging": "JA" }
        """.trimIndent())
    }

    @Test
    fun `skal returnere kanStarteOppfolging - ALLEREDE_UNDER_OPPFOLGING når bruker allerede under oppfølging`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        setBrukerUnderOppfolging(aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = false,
        ))
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("kanStarteOppfolging").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolging": "ALLEREDE_UNDER_OPPFOLGING" }
        """.trimIndent())
    }

    // skal endres til egen respons for under 18 når inngar-intern skal få dette fra backend
    @Test
    fun `skal returnere kanStarteOppfolging - JA når veileder har tilgang og under 18`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = true,
        ))
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("kanStarteOppfolging").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolging": "JA_MED_MANUELL_GODKJENNING_PGA_UNDER_18" }
        """.trimIndent())
    }

    @Test
    fun `skal ikke kalle pdl for bosattstatus dersom veileder ikke tilgang til bruker`() {
        // Kallet mot pdl vil feile dersom det blir kalt for en bruker med diskresjonskode hvis veileder ikke har spesielle rettigheter
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
       // setBrukerUnderOppfolging(aktorId)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        val decision = Decision.Deny(
            message = "mangler tilgang til gruppe med navn ${AdGruppeNavn.STRENGT_FORTROLIG_ADRESSE}",
            reason =  "MANGLER_TILGANG_TIL_AD_GRUPPE"
        )
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, decision)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, decision)
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("kanStarteOppfolging").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolging": "IKKE_TILGANG_STRENGT_FORTROLIG_ADRESSE" }
        """.trimIndent())
        verifyNoInteractions(pdlFolkeregisterStatusClient)
    }

    @Test
    fun `skal returnere kanStarteOppfolging - skal returnere hvorfor veileder ikke har tilgang`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)

        listOf(
            AdGruppeNavn.FORTROLIG_ADRESSE to KanStarteOppfolgingDto.IKKE_TILGANG_FORTROLIG_ADRESSE,
            AdGruppeNavn.MODIA_OPPFOLGING to KanStarteOppfolgingDto.IKKE_TILGANG_MODIA,
            AdGruppeNavn.EGNE_ANSATTE to KanStarteOppfolgingDto.IKKE_TILGANG_EGNE_ANSATTE,
            AdGruppeNavn.STRENGT_FORTROLIG_ADRESSE to KanStarteOppfolgingDto.IKKE_TILGANG_STRENGT_FORTROLIG_ADRESSE,
        ).forEach { (adGruppe, kanStarteOppfolgingResult) ->
            val decision = Decision.Deny(
                message = "mangler tilgang til gruppe med navn $adGruppe",
                reason = "MANGLER_TILGANG_TIL_AD_GRUPPE"
            )
            mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, decision)
            mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, decision)
            /* Query is hidden in test/resources/graphl-test :) */
            val result = tester.documentName("kanStarteOppfolging").variable("fnr", fnr.get()).execute()
            result.errors().verify()
            result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolging": "$kanStarteOppfolgingResult" }
        """.trimIndent())
        }
    }

    @Test
    fun `skal returnere kanStarteOppfolging - norsk statsborger - skal returnere hvorfor veileder starte oppfølging på brukere som har feil status i freg`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)

        listOf(
            ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven to KanStarteOppfolgingDto.JA,
            ForenkletFolkeregisterStatus.dNummer to KanStarteOppfolgingDto.JA,
            ForenkletFolkeregisterStatus.doedIFolkeregisteret to KanStarteOppfolgingDto.DOD,
            ForenkletFolkeregisterStatus.forsvunnet to KanStarteOppfolgingDto.IKKE_LOVLIG_OPPHOLD,
            ForenkletFolkeregisterStatus.ikkeBosatt to KanStarteOppfolgingDto.JA_MED_MANUELL_GODKJENNING_PGA_IKKE_BOSATT,
            ForenkletFolkeregisterStatus.opphoert to KanStarteOppfolgingDto.IKKE_LOVLIG_OPPHOLD,
            ForenkletFolkeregisterStatus.ukjent to KanStarteOppfolgingDto.UKJENT_STATUS_FOLKEREGISTERET,
            ForenkletFolkeregisterStatus.ingen_status to KanStarteOppfolgingDto.INGEN_STATUS_FOLKEREGISTERET,
        ).forEach { (status, kanStarteOppfolgingResult) ->
            mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
                fregStatus = status,
                statsborgerskap = norskStatsborgerskap,
                under18 = false,
            ))
            /* Query is hidden in test/resources/graphl-test :) */
            val result = tester.documentName("kanStarteOppfolging").variable("fnr", fnr.get()).execute()
            result.errors().verify()
            result.path("oppfolging").matchesJson("""
                { "kanStarteOppfolging": "$kanStarteOppfolgingResult" }
            """.trimIndent())
        }
    }

    @Test
    fun `skal returnere kanStarteOppfolging - tredjelandsborger - skal returnere hvorfor veileder starte oppfølging på brukere som har feil status i freg`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        val tredjelandsStatsborgerskap = listOf("RUS")
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)

        listOf(
            ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven to KanStarteOppfolgingDto.JA,
            ForenkletFolkeregisterStatus.dNummer to KanStarteOppfolgingDto.JA_MED_MANUELL_GODKJENNING_PGA_DNUMMER_IKKE_EOS,
            ForenkletFolkeregisterStatus.doedIFolkeregisteret to KanStarteOppfolgingDto.DOD,
            ForenkletFolkeregisterStatus.forsvunnet to KanStarteOppfolgingDto.IKKE_LOVLIG_OPPHOLD,
            ForenkletFolkeregisterStatus.ikkeBosatt to KanStarteOppfolgingDto.JA_MED_MANUELL_GODKJENNING_PGA_IKKE_BOSATT,
            ForenkletFolkeregisterStatus.opphoert to KanStarteOppfolgingDto.IKKE_LOVLIG_OPPHOLD,
            ForenkletFolkeregisterStatus.ukjent to KanStarteOppfolgingDto.UKJENT_STATUS_FOLKEREGISTERET,
            ForenkletFolkeregisterStatus.ingen_status to KanStarteOppfolgingDto.INGEN_STATUS_FOLKEREGISTERET,
        ).forEach { (status, kanStarteOppfolgingResult) ->
            mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
                fregStatus = status,
                statsborgerskap = tredjelandsStatsborgerskap,
                under18 = false,
            ))
            /* Query is hidden in test/resources/graphl-test :) */
            val result = tester.documentName("kanStarteOppfolging").variable("fnr", fnr.get()).execute()
            result.errors().verify()
            result.path("oppfolging").matchesJson("""
                { "kanStarteOppfolging": "$kanStarteOppfolgingResult" }
            """.trimIndent())
        }
    }

    @Test
    fun `skal ha tilgang til brukers sjekke veileders tilganger til bruker`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        val enhetId = EnhetId("3131")
        setBrukerUnderOppfolging(aktorId, fnr)
        setBrukerUnderKvp(aktorId, enhetId.get(), veilederUuid.toString())
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockIdenter(fnr, aktorId)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilEnkelttilgangTilBruker(veilederUuid, fnr, Decision.Deny("NEI", "ikke med i pilot"))
        mockPoaoTilgangHarTilgangTilEnhet(veilederUuid, enhetId, Decision.Deny("NEI", "FORDI"))
        mockTiltakshistorikk(fnr, harAktiveDeltakelser = false)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = false,
        ))
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("veilederTilganger").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("veilederTilgang").matchesJson("""
            { 
                "harVeilederLeseTilgangTilBruker": true,
                "harVeilederLeseTilgangTilBrukersEnhet": false,
                "harVeilederLeseTilgangTilBrukersKontorsperre": false,
                "harVeilederTilgangFlytteBrukerTilEgetKontor": true,
                "tilgang": "HAR_TILGANG",
                "harAktiveTiltaksdeltakelserVedFlyttingTilEgetKontor": false,
                "harVeilederTilgangStarteOppfolging": false,
                "kanBeOmEnkelttilgang": false
            }
        """.trimIndent())
        result.path("brukerStatus").matchesJson("""
            { 
                "kontorSperre": {
                    "kontorId": "${enhetId.get()}"
                }
            }
        """.trimIndent())
    }

    @Test
    fun `skal kunne flytte bruker til eget kontor når bruker er under oppfølging og veileder ikke har tilgang til brukers kontor`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        setBrukerUnderOppfolging(aktorId, fnr)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Deny("NEI", "FORDI"))
        mockPoaoTilgangHarTilgangTilEnkelttilgangTilBruker(veilederUuid, fnr, Decision.Deny("NEI", "ikke med i pilot"))
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockTiltakshistorikk(fnr, true)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = false,
        ))
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("veilederTilganger").variable("fnr", fnr.get()).execute()
        result.errors()
            .filter { it.path == "brukerStatus" }
            .verify()
        result.path("veilederTilgang").matchesJson("""
            { 
                "harVeilederLeseTilgangTilBruker": false,
                "harVeilederLeseTilgangTilBrukersEnhet": false,
                "harVeilederTilgangFlytteBrukerTilEgetKontor": true,
                "harAktiveTiltaksdeltakelserVedFlyttingTilEgetKontor": true,
                "harVeilederTilgangStarteOppfolging": false,
                "kanBeOmEnkelttilgang": false
            }
        """.trimIndent())
    }

    @Test
    fun `skal kunne be om enkelttilgang hvis veileder ikke har tilgang til brukers kontor, men er med i pilotprosjekt`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        setBrukerUnderOppfolging(aktorId, fnr)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Deny("NEI", "FORDI"))
        mockPoaoTilgangHarTilgangTilEnkelttilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockTiltakshistorikk(fnr, true)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = false,
        ))
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("veilederTilganger").variable("fnr", fnr.get()).execute()
        result.errors()
            .filter { it.path == "brukerStatus" }
            .verify()
        result.path("veilederTilgang").matchesJson("""
            { 
                "harVeilederLeseTilgangTilBruker": false,
                "harVeilederLeseTilgangTilBrukersEnhet": false,
                "harVeilederTilgangFlytteBrukerTilEgetKontor": true,
                "harAktiveTiltaksdeltakelserVedFlyttingTilEgetKontor": true,
                "harVeilederTilgangStarteOppfolging": false,
                "kanBeOmEnkelttilgang": true
            }
        """.trimIndent())
    }

    @Test
    fun `skal kunne starte oppfølging når bruker ikke er under oppfølging og veileder ikke har tilgang til brukers kontor`() {
        val veilederUuid = UUID.randomUUID()
        val fnr = randomFnr()
        val aktorId = randomAktorId()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Deny("NEI", "FORDI"))
        mockPoaoTilgangHarTilgangTilEnkelttilgangTilBruker(veilederUuid, fnr, Decision.Deny("NEI", "ikke med i pilot"))
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid, fnr, Decision.Permit)
        mockTiltakshistorikk(fnr, false)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = false,
        ))
        val result = tester.documentName("veilederTilganger").variable("fnr", fnr.get()).execute()
        result.errors()
            .filter { it.path == "brukerStatus" }
            .verify()
        result.path("veilederTilgang").matchesJson("""
            { 
                "harVeilederLeseTilgangTilBruker": false,
                "harVeilederLeseTilgangTilBrukersEnhet": false,
                "harVeilederTilgangFlytteBrukerTilEgetKontor": false,
                "harAktiveTiltaksdeltakelserVedFlyttingTilEgetKontor": false,
                "harVeilederTilgangStarteOppfolging": true,
                "kanBeOmEnkelttilgang": false
            }
        """.trimIndent())
    }

    @Test
    fun `skal returnere oppfolgingsperiodene til bruker`() {
        val veilederId = UUID.randomUUID()
        val veilederNavIdent = NavIdent("B143314")
        val enhet = EnhetId("1212")
        val (fnr, aktorId) = defaultBruker()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit, tilgangType = TilgangType.SKRIVE)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit, tilgangType = TilgangType.LESE)
        mockPoaoTilgangHarTilgangTilEnhet(veilederId, enhet, Decision.Permit)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId, Formidlingsgruppe.ISERV, enhet = enhet)
        setAoKontor(fnr, aktorId, enhet.get())
        avsluttOppfolgingManueltSomVeileder(aktorId, veilederNavIdent, "fordi")

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("getOppfolgingsperioder").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolgingsPerioder").matchesJson("""
            [ { avsluttetAv: "${veilederNavIdent.get()}" } ]
        """.trimIndent())
    }

    @Test
    fun `skal returnere kvp-perioder i oppfolgingsperiodene når veileder har tilgang til enheten`() {
        val veilederId = UUID.randomUUID()
        val veilederNavIdent = NavIdent("B143314")
        val enhet = EnhetId("1212")
        val (fnr, aktorId) = defaultBruker()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit, tilgangType = TilgangType.SKRIVE)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit, tilgangType = TilgangType.LESE)
        mockPoaoTilgangHarTilgangTilEnhetMedSperre(veilederId, enhet, Decision.Permit)
        setBrukerUnderOppfolging(aktorId, fnr)
        val kvpStart = setBrukerUnderKvp(aktorId, enhet.get(), veilederNavIdent.get())

        val result = tester.documentName("getKvpPerioder").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolgingsPerioder").matchesJson("""
            [
                {
                    kvpPerioder: [
                        { startTidspunkt: "${kvpStart.toISOString()}", sluttTidspunkt: null }
                    ]
                }
            ]
        """.trimIndent())
    }

    @Test
    fun `skal filtrene bort kvp-perioder uten å lage error når veileder ikke har tilgang til enheten`() {
        val veilederId = UUID.randomUUID()
        val veilederNavIdent = NavIdent("B143314")
        val enhet = EnhetId("1212")
        val (fnr, aktorId) = defaultBruker()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit, tilgangType = TilgangType.SKRIVE)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit, tilgangType = TilgangType.LESE)
        mockPoaoTilgangHarTilgangTilEnhetMedSperre(veilederId, enhet, Decision.Deny("lol", "fordi"))
        setBrukerUnderOppfolging(aktorId, fnr)
        setBrukerUnderKvp(aktorId, enhet.get(), veilederNavIdent.get())

        val result = tester.documentName("getKvpPerioder").variable("fnr", fnr.get()).execute()

        result.errors().verify()
        result.path("oppfolgingsPerioder").matchesJson("""
            [
                {
                    kvpPerioder: []
                }
            ]
        """.trimIndent())
    }

    @Test
    fun `skal returnere oppfolgingsperiode oppslatt med id`() {
        val veilederNavIdent = NavIdent("B143314")
        val veilederUuid = UUID.randomUUID()
        val enhet = EnhetId("1212")
        val (fnr, aktorId) = defaultBruker()
        mockPoaoAdminInternBrukerAuth(veilederUuid, veilederNavIdent, aktorId, fnr)
        mockArenaHentOppfolgingsTilstand(fnr)
        val periodeId = setBrukerUnderOppfolging(aktorId, fnr)
        setAoKontor(fnr, aktorId, enhet.get())
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit, tilgangType = TilgangType.SKRIVE)
        mockPoaoTilgangHarTilgangTilEnhet(veilederUuid, enhet)
        avsluttOppfolgingManueltSomVeileder(aktorId, veilederNavIdent, "fordi")

        val result = tester
            .documentName("getOppfolgingsperiodeById")
            .variable("id", periodeId.toString())
            .execute()
        result.errors().verify()
        result.path("oppfolgingsperiode").matchesJson("""
            {
                "aktorId": "${aktorId.get()}",
                "kontor": null,
                "startet": {
                    "startetAvType": "BRUKER",
                    "registreringsType": "ARBEIDSSOKER_REGISTRERING"
                },
                "avsluttet": {
                    "avsluttetAv": "${veilederNavIdent.get()}",
                    "avsluttetAvType": "VEILEDER",
                    "avregistreringsType": "ManuellAvregistrering"
                }
            }
        """.trimIndent())
    }

    @Test
    fun `skal returnere apen oppfolgingsperiode uten sluttidspunkt og avsluttet-info`() {
        val enhet = EnhetId("1212")
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        val veilederNavIdent = NavIdent("A123123")
        mockPoaoAdminInternBrukerAuth(veilederUuid, veilederNavIdent, aktorId, fnr)
        mockArenaHentOppfolgingsTilstand(fnr)
        val periodeId = setBrukerUnderOppfolging(aktorId, fnr)
        setAoKontor(fnr, aktorId, enhet.get())

        val result = tester
            .documentName("getOppfolgingsperiodeById")
            .variable("id", periodeId.toString())
            .execute()

        result.errors().verify()
        result.path("oppfolgingsperiode").matchesJson("""
            {
                "aktorId": "${aktorId.get()}",
                "kontor": "${enhet.get()}",
                "sluttTidspunkt": null,
                "startet": {
                    "startetAvType": "BRUKER",
                    "registreringsType": "ARBEIDSSOKER_REGISTRERING"
                },
                "avsluttet": null
            }
        """.trimIndent())
    }

    @Test
    fun `skal returnere null ved oppslag pa ukjent oppfolgingsperiode-id`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        val veilederNavIdent = NavIdent("A123123")
        mockPoaoAdminInternBrukerAuth(veilederUuid, veilederNavIdent, aktorId, fnr)

        val result = tester
            .documentName("getOppfolgingsperiodeById")
            .variable("id", UUID.randomUUID().toString())
            .execute()

        result.errors().verify()
        result.path("oppfolgingsperiode").valueIsNull()
    }

    @Test
    fun `skal returnere feil nar poao-admin mangler admin-scope`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederNavIdent = NavIdent("A123123")
        val veilederUuid = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederUuid,  aktorId, fnr, veilederNavIdent)

        val result = tester
            .documentName("getOppfolgingsperiodeById")
            .variable("id", UUID.randomUUID().toString())
            .execute()

        result.errors()
            .expect { it.path == "oppfolgingsperiode" && it.message == "Mangler påkrevd scope: admin" }
            .verify()
    }

    @Test
    fun `skal returnere manuell status og reservert på bruker`() {
        val veilederId = UUID.randomUUID()
        val navIdent = NavIdent("A123123")
        val (fnr, aktorId) = defaultBruker()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId)
        setManuellStatus(aktorId)
        setTilordnetVeileder(aktorId, navIdent)
        mockDigdir(fnr, reservertMotDigitalKommunikasjon = true, kanVarsles = false)
        mockTiltakshistorikk(fnr, harAktiveDeltakelser = true)
        `when`(isOppfolgingstilfelleClient.hentStatus(fnr)).thenReturn(OppfolgingstilfelleStatus.SYKMELDT_UTEN_ARBEIDSGIVER)
        mockVeilarbArenaOppfolgingsStatus(fnr= fnr, formidlingsgruppe = Formidlingsgruppe.ISERV, kanEnkeltReaktiveres = true)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("hentBrukerStatus").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("brukerStatus").matchesJson(
            """
            { 
              "manuell": {
                "erManuell": true,
                "begrunnelse": "Fordi",
                "endretAvType": "NAV",
                "endretAvIdent": "A112211"
              },
              "kontorSperre": null,
              "erKontorsperret": false,
              "krr": {
                  "registrertIKrr": true,
                  "reservertIKrr": true,
                  "kanVarsles": false
              },
              "veilederTilordning": {
                "veilederIdent": "${navIdent}"
              },
              "harAktiveTiltaksdeltakelser": true,
              "sykmeldtStatus": "SYKMELDT_UTEN_ARBEIDSGIVER"
            }
        """.trimIndent())
    }

    @Test
    fun `sykmeldtStatus gir feltfeil for eksternbruker uten å skjule andre felt`() {
        val (fnr, _) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)

        val result = tester
            .document("""
                query(${'$'}fnr: String!) {
                    brukerStatus(fnr: ${'$'}fnr) { ident sykmeldtStatus }
                    utmeldingskandidatTag(fnr: ${'$'}fnr)
                }
            """.trimIndent())
            .variable("fnr", fnr.get())
            .execute()

        result.errors()
            .expect {
                it.path == "brukerStatus.sykmeldtStatus" &&
                    it.message == "Ikke tilgang til sykmeldtStatus: Eksternbrukere har ikke tilgang til dette API-et" &&
                    it.extensions.isEmpty()
            }
            .expect {
                it.path == "utmeldingskandidatTag" &&
                    it.message == "Ikke tilgang til utmeldingskandidatTag: Eksternbrukere har ikke tilgang til dette API-et" &&
                    it.extensions.isEmpty()
            }
            .verify()
        result.path("brukerStatus.sykmeldtStatus").valueIsNull()
        result.path("brukerStatus.ident").entity<String>().isEqualTo(fnr.get())
        result.path("utmeldingskandidatTag").valueIsNull()
        verifyNoInteractions(isOppfolgingstilfelleClient)
    }

    @Test
    fun `sykmeldtStatus returnerer status for internbruker med tilgang`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederId = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit)
        `when`(isOppfolgingstilfelleClient.hentStatus(fnr))
            .thenReturn(OppfolgingstilfelleStatus.SYKMELDT_UTEN_ARBEIDSGIVER)

        val result = tester
            .document("""query(${'$'}fnr: String!) { brukerStatus(fnr: ${'$'}fnr) { sykmeldtStatus } }""")
            .variable("fnr", fnr.get())
            .execute()

        result.errors().verify()
        result.path("brukerStatus.sykmeldtStatus").entity<String>().isEqualTo("SYKMELDT_UTEN_ARBEIDSGIVER")
    }

    @Test
    fun `sykmeldtStatus returnerer null uten feil når status mangler`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederId = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Permit)
        `when`(isOppfolgingstilfelleClient.hentStatus(fnr)).thenReturn(null)

        val result = tester
            .document("""query(${'$'}fnr: String!) { brukerStatus(fnr: ${'$'}fnr) { sykmeldtStatus } }""")
            .variable("fnr", fnr.get())
            .execute()

        result.errors().verify()
        result.path("brukerStatus.sykmeldtStatus").valueIsNull()
    }

    @Test
    fun `internbruker uten tilgang til enhet skal bare kunne se at hen ikke har tilgang`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederId = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, Decision.Deny("NOPE", "REASONS"))
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederId, fnr, Decision.Permit)
        mockTiltakshistorikk(fnr, harAktiveDeltakelser = true)

        val result = tester.documentName("altQuery").variable("fnr", fnr.get()).execute()
        result.errors()
            .expect { it.path == "oppfolgingsPerioder" && it.message == "NavAnsattTilgangTilEksternBrukerPolicyInput fikk deny" }
            .expect { it.path == "oppfolgingsEnhet" && it.message == "Ikke tilgang til oppfolgingsEnhet: Veileder har ikke tilgang til bruker" }
            .expect { it.path == "brukerStatus" && it.message == "Ikke tilgang til brukerStatus: Veileder har ikke tilgang til bruker" }
            .verify()
        result.path("veilederTilgang").matchesJson("""
            {
                "harVeilederLeseTilgangTilBruker": false,
                "harVeilederLeseTilgangTilBrukersKontorsperre": true,
                "tilgang": "IKKE_TILGANG_ENHET",
                "harAktiveTiltaksdeltakelserVedFlyttingTilEgetKontor": true,
                "harVeilederTilgangStarteOppfolging": true
            }
        """.trimIndent())
        result.path("oppfolging").matchesJson("""
            {
                "kanStarteOppfolging": "JA",
                "erUnderOppfolging": null
            }
        """.trimIndent())

    }

    @Test
    fun `internbruker uten tilgang til kode 7-bruker skal bare kunne se at hen ikke har tilgang`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederId = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederId, aktorId, fnr)
        val decision = Decision.Deny(AdGruppeNavn.FORTROLIG_ADRESSE, "MANGLER_TILGANG_TIL_AD_GRUPPE")
        mockPoaoTilgangHarTilgangTilBruker(veilederId, fnr, decision)
        mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederId, fnr, decision)
        mockTiltakshistorikk(fnr, harAktiveDeltakelser = true)

        val result = tester.documentName("altQuery").variable("fnr", fnr.get()).execute()
        result.errors()
            .expect { it.path == "oppfolgingsPerioder" && it.message == "NavAnsattTilgangTilEksternBrukerPolicyInput fikk deny" }
            .expect { it.path == "oppfolgingsEnhet" && it.message == "Ikke tilgang til oppfolgingsEnhet: Veileder har ikke tilgang til bruker" }
            .expect { it.path == "brukerStatus" && it.message == "Ikke tilgang til brukerStatus: Veileder har ikke tilgang til bruker" }
            .verify()
        result.path("veilederTilgang").matchesJson("""
            {
                "harVeilederLeseTilgangTilBruker": false,
                "harVeilederLeseTilgangTilBrukersKontorsperre": true,
                "tilgang": "IKKE_TILGANG_FORTROLIG_ADRESSE",
                "harAktiveTiltaksdeltakelserVedFlyttingTilEgetKontor": null,
                "harVeilederTilgangStarteOppfolging": false
            }
        """.trimIndent())
        result.path("oppfolging").matchesJson("""
            {
                "kanStarteOppfolging": "IKKE_TILGANG_FORTROLIG_ADRESSE",
                "erUnderOppfolging": null
            }
        """.trimIndent())
    }

    @Test
    fun `eksternbruker skal ikke kunne spørre om oppfølgingsenhet med nivå 3`() {
        val (fnr, _) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå3)
        val kontor = "4412"
        val kontorNavn = "Ukjent enhet"
        mockPoaoTilgangTilgangsAttributter(
            kontor,
            false,
            null
        )

        val result = tester.documentName("getEnhetQuery").variable("fnr", fnr.get()).execute()

        result.path("oppfolgingsEnhet.enhet").matchesJson("""
            { "id": "${kontor}", "kilde": "NORG", "navn": "${kontorNavn}" }
        """.trimIndent())
    }

    @Test
    fun `eksternbruker skal ikke kunne spørre om veilederTilgang eller kanStarteOppfolging`() {
        val (fnr, _) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        mockPoaoTilgangTilgangsAttributter(
            "2112",
            false,
            null
        )

        val result = tester.documentName("altQuery").variable("fnr", fnr.get()).execute()
        result.errors()
            .expect { it.path == "veilederTilgang" && it.message == "Må være intern bruker" }
            .expect { it.path == "oppfolging.kanStarteOppfolging" && it.message == "Må være intern bruker" }
            .verify()
    }

    @Test
    fun `eksternbruker skal kunne spørre om kanStarteOppfolgingEkstern`() {
        val (fnr, _) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        mockPoaoTilgangTilgangsAttributter(
            "2112",
            false,
            null
        )

        val result = tester.documentName("kanStarteOppfolgingEkstern").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolgingEkstern": JA }
        """.trimIndent())
    }

    @Test
    fun `egen avslutningsstatus gir GraphQL-feil ved oppslagsfeil`() {
        val (fnr, aktorId) = defaultBruker()
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId)
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        `when`(aapClient.harAap(fnr.get())).thenThrow(IllegalStateException("AAP status utilgjengelig"))

        val result = tester.document("{ oppfolging { kanAvslutteOppfolging } }").execute()

        result.errors().expect {
            it.path == "oppfolging.kanAvslutteOppfolging"
        }.verify()
        result.path("oppfolging.kanAvslutteOppfolging").valueIsNull()
    }

    @Test
    fun `skal returnere kanStarteOppfolgingEkstern - JA_MED_MANUELL_GODKJENNING_PGA_UNDER_18 hvis bruker er under 18`() {
        val (fnr, _) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        mockPoaoTilgangTilgangsAttributter(
            "2112",
            false,
            null
        )
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = true,
        ))

        val result = tester.documentName("kanStarteOppfolgingEkstern").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolgingEkstern": JA_MED_MANUELL_GODKJENNING_PGA_UNDER_18 }
        """.trimIndent())
    }

    @Test
    fun `skal returnere kanStarteOppfolgingEkstern - ALLEREDE_UNDER_OPPFOLGING når bruker allerede under oppfølging og under 18`() {
        val (fnr, aktorId) = defaultBruker()
        mockEksternBrukerAuthOk(fnr)
        mockEksternbrukerErInnlogget(fnr, AuthService.SikkerthetsNivå.Nivå4)
        mockPoaoTilgangTilgangsAttributter(
            "2112",
            false,
            null
        )
        setBrukerUnderOppfolging(aktorId, fnr)
        mockPdlFolkeregisterStatus(fnr, FregStatusOgStatsborgerskap(
            fregStatus = ForenkletFolkeregisterStatus.bosattEtterFolkeregisterloven,
            statsborgerskap = norskStatsborgerskap,
            under18 = true,
        ))
        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("kanStarteOppfolgingEkstern").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("oppfolging").matchesJson("""
            { "kanStarteOppfolgingEkstern": "ALLEREDE_UNDER_OPPFOLGING" }
        """.trimIndent())
    }

    @Test
    fun `skal returnere kandidatForUtmeldingTag`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockVeilarbArenaOppfolgingsBruker(fnr, Formidlingsgruppe.ISERV)
        setBrukerUnderOppfolging(aktorId, fnr)
        val oppfolgingsperiode = hentOppfolgingsperioder(fnr).first { it.sluttDato == null }
        lagreKandidatForUtmelding(fnr, oppfolgingsperiode.uuid)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("hentKandidatForUtmeldingTag").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("utmeldingskandidatTag").matchesJson("""
            "ARBEIDSSOKERPERIODE_AVSLUTTET_IKKE_LEVERT_MELDEKORT"
        """.trimIndent())
    }

    @Test
    fun `skal returnere null hvis ikke kandidat for utmelding`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockVeilarbArenaOppfolgingsBruker(fnr, Formidlingsgruppe.ISERV)
        setBrukerUnderOppfolging(aktorId, fnr)

        /* Query is hidden in test/resources/graphl-test :) */
        val result = tester.documentName("hentKandidatForUtmeldingTag").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("utmeldingskandidatTag").equals(null)
    }

    @Test
    fun `utmeldingskandidat, aktivForlengelse - skal returnere aktiv forlengelse`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        val enhetId = EnhetId("1234")
        mockPoaoTilgangHarTilgangTilEnhet(veilederUuid, enhetId)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockVeilarbArenaOppfolgingsBruker(fnr, Formidlingsgruppe.ISERV)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId, Formidlingsgruppe.ARBS)
        setAoKontor(fnr, aktorId, enhetId.get())
        val oppfolgingsperiode = hentOppfolgingsperioder(fnr).first { it.sluttDato == null }
        lagreKandidatForUtmelding(fnr, oppfolgingsperiode.uuid)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit, tilgangType = TilgangType.SKRIVE)
        val forlengetTil = LocalDate.now().plusDays(30)
        forlengKandidatForUtmelding(fnr, forlengetTil)

        val result = tester.documentName("hentUtmeldingskandidat").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        val kandidat = result.path("utmeldingskandidat")
            .entity<UtmeldingskandidatDto>()
            .get()

        val forlengelse = kandidat.aktivForlengelse
        assertNotNull(forlengelse)
        assertEquals(forlengelse.utfortAv, "A123456")
        assertEquals(forlengelse.forlengetTil, forlengetTil.toString())
        assertNull(kandidat.tag)
        assertEquals(kandidat.utmeldingskandidatHendelser?.size, 2)
        kandidat.utmeldingskandidatHendelser?.find { it.type == KandidatForUtmeldingHendelseTypeDto.ARBEIDSSOKERPERIODE_AVSLUTTET_IKKE_LEVERT_MELDEKORT }?.let { hendelse ->
            assertEquals(hendelse.utfortAv, "A123123")
        } ?: fail("Mangler ARBEIDSSOKERPERIODE_AVSLUTTET_IKKE_LEVERT_MELDEKORT-hendelse")
        kandidat.utmeldingskandidatHendelser?.find { it.type == KandidatForUtmeldingHendelseTypeDto.FORLENGELSE_OPPRETTET }?.let { hendelse ->
            assertEquals(hendelse.utfortAv, "A123456")
        } ?: fail("Mangler FORLENGELSE_OPPRETTET-hendelse")
    }

    @Test
    fun `utmeldingskandidat, ingen forlengelse`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        val enhetId = EnhetId("1234")
        mockPoaoTilgangHarTilgangTilEnhet(veilederUuid, enhetId)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockVeilarbArenaOppfolgingsBruker(fnr, Formidlingsgruppe.ISERV)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId, Formidlingsgruppe.ARBS)
        setAoKontor(fnr, aktorId, enhetId.get())
        val oppfolgingsperiode = hentOppfolgingsperioder(fnr).first { it.sluttDato == null }
        lagreKandidatForUtmelding(fnr, oppfolgingsperiode.uuid)

        val result = tester.documentName("hentUtmeldingskandidat").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        val kandidat = result.path("utmeldingskandidat")
            .entity<UtmeldingskandidatDto>()
            .get()

        assertNotNull(kandidat)
        assertNull(kandidat.aktivForlengelse)
        assertEquals(kandidat.tag, KandidatForUtmeldingTagDto.ARBEIDSSOKERPERIODE_AVSLUTTET_IKKE_LEVERT_MELDEKORT)
        assertEquals(kandidat.utmeldingskandidatHendelser?.size, 1)
        val hendelse = kandidat.utmeldingskandidatHendelser?.first()!!
        assertEquals(hendelse.utfortAv, "A123123")
        assertEquals(hendelse.type, KandidatForUtmeldingHendelseTypeDto.ARBEIDSSOKERPERIODE_AVSLUTTET_IKKE_LEVERT_MELDEKORT)
    }

    @Test
    fun `ikke utmeldingskandidat - returnerer null`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        val enhetId = EnhetId("1234")
        mockPoaoTilgangHarTilgangTilEnhet(veilederUuid, enhetId)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)
        mockVeilarbArenaOppfolgingsBruker(fnr, Formidlingsgruppe.ISERV)
        setBrukerUnderOppfolging(aktorId, fnr)
        setLocalArenaOppfolging(aktorId, Formidlingsgruppe.ARBS)
        setAoKontor(fnr, aktorId, enhetId.get())
        hentOppfolgingsperioder(fnr).first { it.sluttDato == null }

        val result = tester.documentName("hentUtmeldingskandidat").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("utmeldingskandidat").equals(null)
    }

    @Test
    fun `ikke under oppfølging - returnerer null`() {
        val (fnr, aktorId) = defaultBruker()
        val veilederUuid = UUID.randomUUID()
        val enhetId = EnhetId("1234")
        mockPoaoTilgangHarTilgangTilEnhet(veilederUuid, enhetId)
        mockInternBrukerAuthOk(veilederUuid, aktorId, fnr)
        mockPoaoTilgangHarTilgangTilBruker(veilederUuid, fnr, Decision.Permit)

        val result = tester.documentName("hentUtmeldingskandidat").variable("fnr", fnr.get()).execute()
        result.errors().verify()
        result.path("utmeldingskandidat").matchesJson("""
            {
              "aktivForlengelse": null,
              "utmeldingskandidatHendelser": [],
              "tag": null
            }
        """.trimIndent())
    }
}
