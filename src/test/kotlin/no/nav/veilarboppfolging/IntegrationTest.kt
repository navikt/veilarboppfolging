package no.nav.veilarboppfolging

import com.nimbusds.jwt.JWTClaimsSet
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Optional
import java.util.UUID
import no.nav.common.auth.context.AuthContextHolder
import no.nav.common.auth.context.UserRole
import no.nav.common.client.aktoroppslag.AktorOppslagClient
import no.nav.common.client.aktoroppslag.BrukerIdenter
import no.nav.common.client.norg2.Enhet
import no.nav.common.client.norg2.Norg2Client
import no.nav.common.json.JsonUtils
import no.nav.common.token_client.client.TokenXOnBehalfOfTokenClient
import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.Fnr
import no.nav.common.types.identer.NavIdent
import no.nav.paw.arbeidssokerregisteret.api.v1.AvsluttetAarsakType
import no.nav.poao_tilgang.api.dto.response.Diskresjonskode
import no.nav.poao_tilgang.api.dto.response.TilgangsattributterResponse
import no.nav.poao_tilgang.client.Decision
import no.nav.poao_tilgang.client.NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilEksternBrukerPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilEnkelttilgangEksternBrukerPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilNavEnhetMedSperrePolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilNavEnhetPolicyInput
import no.nav.poao_tilgang.client.PoaoTilgangClient
import no.nav.poao_tilgang.client.TilgangType
import no.nav.poao_tilgang.client.api.ApiResult
import no.nav.poao_tilgang.client.api.NetworkApiException
import no.nav.pto_schema.enums.arena.Formidlingsgruppe
import no.nav.pto_schema.enums.arena.Hovedmaal
import no.nav.pto_schema.enums.arena.Kvalifiseringsgruppe
import no.nav.tms.varsel.builder.BuilderEnvironment
import no.nav.veilarboppfolging.arbeidssokerperiode.AktivArbeidssokerperiode
import no.nav.veilarboppfolging.arbeidssokerperiode.AktivArbeidssokerperiodeRepository
import no.nav.veilarboppfolging.client.aap.AapClient
import no.nav.veilarboppfolging.client.aoKontor.AoKontorClient
import no.nav.veilarboppfolging.client.digdir_krr.DigdirClient
import no.nav.veilarboppfolging.client.digdir_krr.KRRData
import no.nav.veilarboppfolging.client.isoppfolgingstilfelle.IsOppfolgingstilfelleClient
import no.nav.veilarboppfolging.client.isoppfolgingstilfelle.OppfolgingstilfelleDTO
import no.nav.veilarboppfolging.client.norg.INorgTilhorighetClient
import no.nav.veilarboppfolging.client.oppgave.OppgaveClient
import no.nav.veilarboppfolging.client.pdl.FregStatusOgStatsborgerskap
import no.nav.veilarboppfolging.client.pdl.GTType
import no.nav.veilarboppfolging.client.pdl.GeografiskTilknytningClient
import no.nav.veilarboppfolging.client.pdl.GeografiskTilknytningNr
import no.nav.veilarboppfolging.client.pdl.PdlFolkeregisterStatusClient
import no.nav.veilarboppfolging.client.tiltakshistorikk.TiltakshistorikkClient
import no.nav.veilarboppfolging.client.uforetrygd.UforetrygdClient
import no.nav.veilarboppfolging.client.ungdomsprogram.UngdomsprogramClient
import no.nav.veilarboppfolging.client.veilarbarena.ArenaOppfolginsBrukerOppslagResult
import no.nav.veilarboppfolging.client.veilarbarena.ArenaRegistreringResultat
import no.nav.veilarboppfolging.client.veilarbarena.RegistrerIArenaError
import no.nav.veilarboppfolging.client.veilarbarena.RegistrerIArenaSuccess
import no.nav.veilarboppfolging.client.veilarbarena.RegistrerIkkeArbeidssokerDto
import no.nav.veilarboppfolging.client.veilarbarena.VeilarbArenaOppfolgingsBruker
import no.nav.veilarboppfolging.client.veilarbarena.VeilarbArenaOppfolgingsStatus
import no.nav.veilarboppfolging.client.veilarbarena.VeilarbarenaClient
import no.nav.veilarboppfolging.config.EnvironmentProperties
import no.nav.veilarboppfolging.config.KafkaProperties
import no.nav.veilarboppfolging.controller.OppfolgingV3Controller
import no.nav.veilarboppfolging.controller.SakController
import no.nav.veilarboppfolging.controller.v3.request.OppfolgingRequest
import no.nav.veilarboppfolging.kandidatForUtmelding.FilterkategoriRepository
import no.nav.veilarboppfolging.kandidatForUtmelding.FjernKandidatForUtmeldingService
import no.nav.veilarboppfolging.kandidatForUtmelding.ForlengelseDTO
import no.nav.veilarboppfolging.kandidatForUtmelding.KandidatForUtmeldingController
import no.nav.veilarboppfolging.kandidatForUtmelding.KandidatForUtmeldingRepository
import no.nav.veilarboppfolging.kandidatForUtmelding.KandidatForUtmeldingService
import no.nav.veilarboppfolging.kandidatForUtmelding.RepubliserKandidatForUtmeldingService
import no.nav.veilarboppfolging.kandidatForUtmelding.filterhendelse.FilterhendelseRecord
import no.nav.veilarboppfolging.kandidatForUtmelding.hendelser.ArbeidssokerperiodeAvsluttetHendelseType
import no.nav.veilarboppfolging.kandidatForUtmelding.hendelser.ArbeidssøkerPeriodeAvsluttet
import no.nav.veilarboppfolging.kandidatForUtmelding.hendelser.KandidatForUtmeldingHendelseUtfortAvType
import no.nav.veilarboppfolging.oppfolgingsbruker.BrukerRegistrant
import no.nav.veilarboppfolging.oppfolgingsbruker.SystemRegistrant
import no.nav.veilarboppfolging.oppfolgingsbruker.VeilederRegistrant
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.ArenaOppfolgingService
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.LocalArenaOppfolging
import no.nav.veilarboppfolging.oppfolgingsbruker.inngang.AktiverBrukerManueltService
import no.nav.veilarboppfolging.oppfolgingsbruker.inngang.OppfolgingStartBegrunnelseFraSystem
import no.nav.veilarboppfolging.oppfolgingsbruker.inngang.OppfolgingsRegistrering
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.ManuellAvregistrering
import no.nav.veilarboppfolging.oppfolgingsperioderHendelser.OppfolgingsHendelseDto
import no.nav.veilarboppfolging.repository.ArbeidsoppfolgingskontorRepository
import no.nav.veilarboppfolging.repository.KvpRepository
import no.nav.veilarboppfolging.repository.ManuellStatusRepository
import no.nav.veilarboppfolging.repository.OppfolgingsPeriodeRepository
import no.nav.veilarboppfolging.repository.OppfolgingsStatusRepository
import no.nav.veilarboppfolging.repository.SakRepository
import no.nav.veilarboppfolging.repository.VeilederTilordningerRepository
import no.nav.veilarboppfolging.repository.entity.ManuellStatusEntity
import no.nav.veilarboppfolging.repository.enums.KodeverkBruker
import no.nav.veilarboppfolging.service.AuthService
import no.nav.veilarboppfolging.service.AvsluttOppfolgingService
import no.nav.veilarboppfolging.service.MetricsService
import no.nav.veilarboppfolging.service.OppfolgingService
import no.nav.veilarboppfolging.service.StartOppfolgingService
import no.nav.veilarboppfolging.sykmeldingstatus.SisteSykmeldingstatusRepository
import no.nav.veilarboppfolging.sykmeldingstatus.SisteSykmeldingstatusService
import no.nav.veilarboppfolging.test.DbTestUtils
import no.nav.veilarboppfolging.tokenClient.ErrorMappedAzureAdMachineToMachineTokenClient
import no.nav.veilarboppfolging.tokenClient.ErrorMappedAzureAdOnBehalfOfTokenClient
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.kafka.test.context.EmbeddedKafka
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.web.context.WebApplicationContext

@EmbeddedKafka(partitions = 1)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
open class IntegrationTest {

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeClass() {
            BuilderEnvironment.extend(mapOf(
                "NAIS_APP_NAME" to "some-value",
                "NAIS_NAMESPACE" to "some-value",
                "NAIS_CLUSTER_NAME" to "some-value"
            ))
        }
    }

    @MockitoBean
    private lateinit var veilarbarenaClient: VeilarbarenaClient

    @LocalServerPort
    var port: Int = 0

    @Autowired
    lateinit var webApplicationContext: WebApplicationContext

    @MockitoBean
    lateinit var authContextHolder: AuthContextHolder

    @MockitoBean
    lateinit var azureAdOnBehalfOfTokenClient: ErrorMappedAzureAdOnBehalfOfTokenClient

    @MockitoBean
    lateinit var tokenXOnBehalfOfTokenClient: TokenXOnBehalfOfTokenClient

    @MockitoBean
    lateinit var norg2Client: Norg2Client

    @MockitoBean
    lateinit var digdir: DigdirClient

    @MockitoBean
    lateinit var geografiskTilknytningClient: GeografiskTilknytningClient

    @MockitoBean
    lateinit var pdlFolkeregisterStatusClient: PdlFolkeregisterStatusClient

    @MockitoBean
    lateinit var environmentProperties: EnvironmentProperties

    @MockitoBean
    lateinit var metricsService: MetricsService

    @Autowired
    lateinit var aktorOppslagClient: AktorOppslagClient

    @Autowired
    lateinit var authService: AuthService

    @Autowired
    lateinit var oppfolgingV3Controller: OppfolgingV3Controller

    @Autowired
    lateinit var oppfolgingService: OppfolgingService

    @Autowired
    lateinit var startOppfolgingService: StartOppfolgingService

    @Autowired
    lateinit var avsluttOppfolgingService: AvsluttOppfolgingService

    @Autowired
    lateinit var oppfolgingsPeriodeRepository: OppfolgingsPeriodeRepository

    @Autowired
    lateinit var sakController: SakController

    @Autowired
    lateinit var kandidatForUtmeldingController: KandidatForUtmeldingController

    @Autowired
    lateinit var arenaOppfolgingService: ArenaOppfolgingService

    @Autowired
    lateinit var oppfolgingsStatusRepository: OppfolgingsStatusRepository

    @Autowired
    lateinit var manuellStatusRepository: ManuellStatusRepository

    @Autowired
    lateinit var kvpRepository: KvpRepository

    @MockitoBean
    lateinit var azureMachineToMachineTokenClient: ErrorMappedAzureAdMachineToMachineTokenClient

    @Autowired
    lateinit var sakRepository: SakRepository

    @Autowired
    lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    lateinit var namedParameterJdbcTemplate: NamedParameterJdbcTemplate

    @Autowired
    lateinit var poaoTilgangClient: PoaoTilgangClient

    @Autowired
    lateinit var inorg: INorgTilhorighetClient

    @Autowired
    lateinit var aktiverBrukerManueltService: AktiverBrukerManueltService

    @Autowired
    lateinit var veilederTilordningerRepository: VeilederTilordningerRepository

    @Autowired
    lateinit var arbeidsoppfolgingskontorRepository: ArbeidsoppfolgingskontorRepository

    @Autowired
    lateinit var kafkaProperties: KafkaProperties

    @Autowired
    lateinit var template: NamedParameterJdbcTemplate

    @MockitoBean
    lateinit var tiltakshistorikkClient: TiltakshistorikkClient

    @MockitoBean
    lateinit var oppgaveClient: OppgaveClient

    @MockitoBean
    lateinit var ungdomsprogramClient: UngdomsprogramClient

    @MockitoBean
    lateinit var aapClient: AapClient

    @MockitoBean
    lateinit var uforetrygdClient: UforetrygdClient

    @MockitoBean
    lateinit var aoKontorClient: AoKontorClient

    @MockitoBean
    lateinit var isOppfolgingstilfelleClient: IsOppfolgingstilfelleClient

    @Autowired
    lateinit var kandidatForUtmeldingService: KandidatForUtmeldingService

    @Autowired
    lateinit var fjernKandidatForUtmeldingService: FjernKandidatForUtmeldingService

    @Autowired
    lateinit var republiserKandidatForUtmeldingService: RepubliserKandidatForUtmeldingService

    @Autowired
    lateinit var kandidatForUtmeldingRepository: KandidatForUtmeldingRepository

    @Autowired
    lateinit var filterkategoriRepository: FilterkategoriRepository

    @Autowired
    lateinit var aktivArbeidssokerperiodeRepository: AktivArbeidssokerperiodeRepository

    @Autowired
    lateinit var sisteSykmeldingstatusRepository: SisteSykmeldingstatusRepository

    @Autowired
    lateinit var sisteSykmeldingstatusService: SisteSykmeldingstatusService

    @BeforeEach
    fun beforeEach() {
        DbTestUtils.cleanupTestDb(jdbcTemplate)
    }

    fun startOppfolgingSomArbeidsoker(aktørId: AktorId, fnr: Fnr) {
        val bruker = OppfolgingsRegistrering.arbeidssokerRegistrering(fnr, aktørId, BrukerRegistrant(fnr))
        startOppfolgingService.startOppfolgingHvisIkkeAlleredeStartet(bruker)
    }

    fun startOppfolgingSomISyfo(aktørId: AktorId, fnr: Fnr) {
        val bruker = OppfolgingsRegistrering.systemRegistrering(fnr, aktørId, SystemRegistrant("ISYFO"),
            OppfolgingStartBegrunnelseFraSystem.SYKMELDT_UTEN_ARBEIDSGIVER_4_UKER, null)
        startOppfolgingService.startOppfolgingHvisIkkeAlleredeStartet(bruker)
    }

    fun startOppfolging(aktorId: AktorId, registrering: OppfolgingsRegistrering) {
        startOppfolgingService.startOppfolgingHvisIkkeAlleredeStartet(registrering)
    }

    fun setBrukerUnderOppfolging(aktorId: AktorId, fnr: Fnr): UUID {
        val bruker = OppfolgingsRegistrering.arbeidssokerRegistrering(fnr, aktorId, BrukerRegistrant(fnr))
        oppfolgingsStatusRepository.opprettOppfolging(aktorId)
        return oppfolgingsPeriodeRepository.start(bruker)
    }

    fun lagreKandidatForUtmelding(fnr: Fnr, oppfolgingsperiodeUuid: UUID) {
        val kandidat = ArbeidssøkerPeriodeAvsluttet(
            oppfolgingsperiodeUuid = oppfolgingsperiodeUuid,
            utfortAvType = KandidatForUtmeldingHendelseUtfortAvType.VEILEDER,
            utfortAv = "A123123",
            kilde = "arbeidssøkerregisteret",
            arbeidssokerperiodeAvsluttetHendelseType = ArbeidssokerperiodeAvsluttetHendelseType.ARBEIDSSOKERPERIODE_AVSLUTTET_IKKE_LEVERT_MELDEKORT,
            avslutningsarsak = AvsluttetAarsakType.BEKREFTELSE_IKKE_LEVERT_INNEN_FRIST.toString(),
            hendelseTidspunkt = ZonedDateTime.now().toInstant(),
        )
        kandidatForUtmeldingService.handterUtmeldingsHendelse(fnr,kandidat)
    }

    fun forlengKandidatForUtmelding(fnr: Fnr, forlengTil: LocalDate) {
        val forlengelseDTO = ForlengelseDTO(fnr, forlengTil)
        kandidatForUtmeldingController.forlengOppfolging(forlengelseDTO)
    }

    fun setTilordnetVeileder(aktorId: AktorId, veilederIdent: NavIdent) {
        veilederTilordningerRepository.upsertVeilederTilordning(aktorId, veilederIdent.get())
    }

    fun setBrukerUnderKvp(aktorId: AktorId, enhetId: String, veilederId: String): ZonedDateTime {
        // Running locally and in pipeline don't always return same precision which can make tests fail
        val startTidspunkt = ZonedDateTime.now().truncatedTo(ChronoUnit.MILLIS)
        kvpRepository.startKvp(aktorId, enhetId, veilederId, "fordi", startTidspunkt)
        return startTidspunkt
    }

    fun setLocalArenaOppfolging(aktorId: AktorId, formidlingsgruppe: Formidlingsgruppe = Formidlingsgruppe.IARBS, enhet: EnhetId? = null) {
        oppfolgingsStatusRepository.oppdaterArenaOppfolgingStatus(aktorId, false,
            LocalArenaOppfolging(
                Hovedmaal.BEHOLDEA,
                Kvalifiseringsgruppe.VURDI,
                formidlingsgruppe,
                null,
            ))
    }

    fun setAoKontor(fnr: Fnr, aktorId: AktorId, kontorId: String) {
        val oppfolgingsperiodeId = oppfolgingsPeriodeRepository.hentGjeldendeOppfolgingsperiode(aktorId).get().uuid
        arbeidsoppfolgingskontorRepository.settNavKontor(fnr.get(), aktorId.get(), oppfolgingsperiodeId, kontorId)
    }

    fun setManuellStatus(aktorId: AktorId) {
        manuellStatusRepository.create(ManuellStatusEntity(
            null,
            aktorId.get(),
            true,
            ZonedDateTime.now(),
            "Fordi",
            KodeverkBruker.NAV,
            "A112211"
        ))
    }

    fun hentOppfolgingsperioder(fnr: Fnr) = oppfolgingV3Controller.hentOppfolgingsperioder(OppfolgingRequest(fnr))

    fun avsluttOppfolgingManueltSomVeileder(aktorId: AktorId, veileder: NavIdent = NavIdent("veileder"), begrunnelse: String = "Begrunnelse") {
        avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(
            ManuellAvregistrering(aktorId, VeilederRegistrant(veileder), begrunnelse),
        )
    }

    fun mockSytemBrukerAuthOk(aktørId: AktorId, fnr: Fnr) {
        val claims = JWTClaimsSet.Builder()
            .issuer("microsoftonline.com")
            .claim("azp_name", "cluster:team:veilarbvedtaksstotte")
            .claim("roles", listOf("access_as_application"))
            .build()

        `when`(authContextHolder.idTokenClaims).thenReturn(Optional.of(claims))

        val token = "token"

        `when`(authContextHolder.idTokenString).thenReturn(Optional.of(token))

        `when`(authContextHolder.erSystemBruker()).thenReturn(true)
        `when`(aktorOppslagClient.hentAktorId(fnr)).thenReturn(aktørId)
        `when`(aktorOppslagClient.hentFnr(aktørId)).thenReturn(fnr)
        `when`(aktorOppslagClient.hentIdenter(fnr)).thenReturn(BrukerIdenter(fnr, aktørId, listOf(), listOf()))
    }

    fun mockHentIdenter(fnr: Fnr, aktorId: AktorId, historiskeFnr: List<Fnr> = emptyList()) {
        `when`(aktorOppslagClient.hentIdenter(fnr)).thenReturn(BrukerIdenter(
            fnr,
            aktorId,
            historiskeFnr,
            emptyList()
        ))
    }

    fun mockEksternBrukerAuthOk(fnr: Fnr) {
            `when`(authContextHolder.getRole()).thenReturn(Optional.of(UserRole.EKSTERN))
            `when`(authContextHolder.erEksternBruker()).thenReturn(true)
            `when`(authContextHolder.uid).thenReturn(Optional.of(fnr.get()))
    }

    fun mockInternBrukerAuthOk(veilederIOD: UUID,aktørId: AktorId, fnr: Fnr, navIdent: NavIdent = NavIdent("A123456"), scp: String? = null) {
        val claims = JWTClaimsSet.Builder()
            .issuer("microsoftonline.com")
            .claim("azp_name", "cluster:team:veilarbvedtaksstotte")
            .claim("oid", veilederIOD.toString())
            .let { if (scp != null) it.claim("scp", scp) else it }
            .build()

        `when`(authContextHolder.idTokenClaims).thenReturn(Optional.of(claims))

        val token = "token"

        `when`(authContextHolder.idTokenString).thenReturn(Optional.of(token))

        `when`(authContextHolder.getRole()).thenReturn(Optional.of(UserRole.INTERN))
//        `when`(authContextHolder).thenReturn(Optional.of(UserRole.INTERN))
        `when`(authContextHolder.erInternBruker()).thenReturn(true)
        `when`(authContextHolder.erEksternBruker()).thenReturn(false)
        `when`(authContextHolder.erSystemBruker()).thenReturn(false)
        `when`(aktorOppslagClient.hentAktorId(fnr)).thenReturn(aktørId)
        `when`(aktorOppslagClient.hentFnr(aktørId)).thenReturn(fnr)
        `when`(aktorOppslagClient.hentIdenter(fnr)).thenReturn(BrukerIdenter(fnr, aktørId, listOf(), listOf()))
        `when`(authContextHolder.uid).thenReturn(Optional.of(navIdent.get()))
    }

    fun mockIdenter(fnr: Fnr, aktorId: AktorId, historiskeFnr: List<Fnr> = emptyList()) {
        `when`(aktorOppslagClient.hentIdenter(fnr)).thenReturn(BrukerIdenter(
            fnr,
            aktorId,
            historiskeFnr,
            emptyList()
        ))
    }

    fun mockPdlGeografiskTilknytning(fnr: Fnr, enhetsNr: String, gtType: GTType = GTType.BYDEL) {
        `when`(geografiskTilknytningClient.hentGeografiskTilknytning(fnr))
            .thenReturn(GeografiskTilknytningClient.GeografiskTilknytningOgAdressebeskyttelse(
                GeografiskTilknytningNr(gtType, enhetsNr),
                false)
            )
    }

    fun mockTiltakshistorikk(fnr: Fnr, harAktiveDeltakelser: Boolean = false) {
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(fnr))).thenReturn(harAktiveDeltakelser)

    }

    fun mockUngdomsprogram(fnr: Fnr, erDeltaker: Boolean = false) {
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(fnr)).thenReturn(erDeltaker)
    }

    fun lagreAktivArbeidssoker(
        aktorId: AktorId,
        fnr: Fnr,
        arbeidssokerperiodeId: String = UUID.randomUUID().toString(),
    ) {
        aktivArbeidssokerperiodeRepository.lagreAktivArbeidssokerperiode(
            AktivArbeidssokerperiode(
                arbeidssokerperiodeId = arbeidssokerperiodeId,
                aktorId = aktorId,
                fnr = fnr,
                startetTidspunkt = ZonedDateTime.now().toInstant(),
            )
        )
    }

    fun mockAap(fnr: Fnr, harAap: Boolean = false) {
        `when`(aapClient.harAap(fnr.get())).thenReturn(harAap)
    }

    fun mockAktivtOppfolgingstilfelle(fnr: Fnr, aktivtOppfolgingstilfelle: OppfolgingstilfelleDTO?) {
        `when`(isOppfolgingstilfelleClient.hentAktivtOppfolgingstilfelle(fnr)).thenReturn(aktivtOppfolgingstilfelle)
    }

    fun mockPdlFolkeregisterStatus(fnr: Fnr, status: FregStatusOgStatsborgerskap) {
        `when`(pdlFolkeregisterStatusClient.hentFolkeregisterStatus(fnr)).thenReturn(status)
    }

    fun mockPoaoTilgangTilgangsAttributter(kontor: String, skjermet: Boolean, diskresjonskode: Diskresjonskode? = null) {
        val apiResult = ApiResult.success(TilgangsattributterResponse(
            kontor = kontor,
            skjermet = skjermet,
            diskresjonskode = diskresjonskode
        ))
        doReturn(apiResult).`when`(poaoTilgangClient).hentTilgangsAttributter(anyString())
    }

    fun mockPoaoTilgangTilgangsAttributterFeiler() {
        val apiResult = ApiResult.failure<NetworkApiException>(NetworkApiException(IllegalArgumentException(")")))
        doReturn(apiResult).`when`(poaoTilgangClient).hentTilgangsAttributter(anyString())
    }

    fun mockPoaoTilgangHarTilgangTilBruker(veilederUuid: UUID, fnr: Fnr, decision: Decision, tilgangType: TilgangType = TilgangType.LESE) {
        val policyInput = NavAnsattTilgangTilEksternBrukerPolicyInput(
            navAnsattAzureId = veilederUuid,
            tilgangType = tilgangType,
            norskIdent = fnr.get()
        )
        val apiResult = ApiResult.success(decision)
        doReturn(apiResult).`when`(poaoTilgangClient).evaluatePolicy(policyInput)
    }

    fun mockPoaoTilgangHarTilgangTilBrukerUtenGeografiskTilgangskontroll(veilederUuid: UUID, fnr: Fnr, decision: Decision, tilgangType: TilgangType = TilgangType.LESE) {
        val policyInput = NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput(
            navAnsattAzureId = veilederUuid,
            tilgangType = tilgangType,
            norskIdent = fnr.get()
        )
        val apiResult = ApiResult.success(decision)
        doReturn(apiResult).`when`(poaoTilgangClient).evaluatePolicy(policyInput)
    }

    fun mockPoaoTilgangHarTilgangTilEnkelttilgangTilBruker(veilederUuid: UUID, fnr: Fnr, decision: Decision) {
        val policyInput = NavAnsattTilgangTilEnkelttilgangEksternBrukerPolicyInput(
            navAnsattAzureId = veilederUuid,
            norskIdent = fnr.get()
        )
        val apiResult = ApiResult.success(decision)
        doReturn(apiResult).`when`(poaoTilgangClient).evaluatePolicy(policyInput)
    }

    fun mockEksternbrukerErInnlogget(fnr: Fnr, nivå: AuthService.SikkerthetsNivå) {

        `when`(authContextHolder.getUid()).thenReturn(Optional.of(fnr.get()))
        `when`(authContextHolder.getIdTokenClaims()).thenReturn(
            Optional.of(JWTClaimsSet.Builder().claim("acr",
                if (nivå == AuthService.SikkerthetsNivå.Nivå3) "Level3" else "Level4").build())// (mapOf("acr" to "Level4")))
        )
    }

    fun mockPoaoTilgangHarTilgangTilEnhet(veilederUuid: UUID, enhetId: EnhetId, result: Decision = Decision.Permit) {
        val policyInput = NavAnsattTilgangTilNavEnhetPolicyInput(veilederUuid, enhetId.get())
        doReturn(ApiResult.success(result)).`when`(poaoTilgangClient).evaluatePolicy(policyInput)
    }

    fun mockPoaoTilgangHarTilgangTilEnhetMedSperre(veilederUuid: UUID, enhetId: EnhetId, result: Decision = Decision.Permit) {
        val policyInput = NavAnsattTilgangTilNavEnhetMedSperrePolicyInput(veilederUuid, enhetId.get())
        doReturn(ApiResult.success(result)).`when`(poaoTilgangClient).evaluatePolicy(policyInput)
    }

    fun mockNorgEnhetsNavn(enhetsNr: String, enhetsNavn: String) {
        val enhet = Enhet().also { it.navn = enhetsNavn }
        `when`(norg2Client.hentEnhet(enhetsNr)).thenReturn(enhet)
    }

    fun mockDigdir(fnr: Fnr, aktiv: Boolean = true, kanVarsles: Boolean = true, reservertMotDigitalKommunikasjon: Boolean = false) {
        `when`(digdir.hentKontaktInfo(fnr)).thenReturn(Optional.of(KRRData(
            aktiv,
            fnr.get(),
             kanVarsles,
            reservertMotDigitalKommunikasjon
        )))
    }

    fun mockVeilarbArenaOppfolgingsStatus(fnr: Fnr, formidlingsgruppe: Formidlingsgruppe? = Formidlingsgruppe.ARBS, kanEnkeltReaktiveres: Boolean? = false, serviceGruppe: String? = "IVURD", oppfolgingsEnhet: String? = "1234", inaktiveringsDato: LocalDate? = null) {
        `when`(veilarbarenaClient.getArenaOppfolgingsstatus(fnr)).thenReturn(
            Optional.of(
                VeilarbArenaOppfolgingsStatus(
                    null,
                    formidlingsgruppe?.name,
                    serviceGruppe,
                    oppfolgingsEnhet,
                    inaktiveringsDato,
                    kanEnkeltReaktiveres
                )
            ))
    }

    fun mockVeilarbArenaOppfolgingsBruker(
        fnr: Fnr,
        formidlingsgruppe: Formidlingsgruppe? = Formidlingsgruppe.ARBS,
        kvalifiseringsgruppe: Kvalifiseringsgruppe = Kvalifiseringsgruppe.BATT,
        oppfolgingsEnhet: String? = "1234",
        iservFraDato: ZonedDateTime = ZonedDateTime.now()) {
        `when`(veilarbarenaClient.hentOppfolgingsbruker(fnr)).thenReturn(
            ArenaOppfolginsBrukerOppslagResult.Success(
                VeilarbArenaOppfolgingsBruker(
                    fnr.get(),
                    formidlingsgruppe?.name,
                    iservFraDato,
                    oppfolgingsEnhet,
                    kvalifiseringsgruppe.name,
                    null,
                    "BEHOLDEA",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                )
            )
        )
    }

    fun mockArenaOppfolgingServiceRegistrerIkkeArbeidssoker(fnr: Fnr) {
        `when`(arenaOppfolgingService.registrerIkkeArbeidssoker(fnr)).thenReturn(
            RegistrerIArenaSuccess(
                RegistrerIkkeArbeidssokerDto(
                    "Bruker reaktivert i Arena",
                    ArenaRegistreringResultat.OK_REGISTRERT_I_ARENA
                )
            )
        )
    }

    fun mockArenaOppfolgingServiceRegistrerIkkeArbeidssokerTekniskFeil(fnr: Fnr) {
        `when`(arenaOppfolgingService.registrerIkkeArbeidssoker(fnr)).thenReturn(
            RegistrerIArenaError(
                "Teknisk feil ved registrering av bruker i Arena",
                RuntimeException("Teknisk feil ved registrering av bruker i Arena")
            )
        )
    }

    fun mockArenaHentOppfolgingsTilstand(fnr: Fnr) {
        `when`(veilarbarenaClient.hentOppfolgingsbruker(fnr)).thenReturn(
            ArenaOppfolginsBrukerOppslagResult.Success(
                VeilarbArenaOppfolgingsBruker(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                )
            )
        )
    }

    private val objectMapper = JsonUtils.getMapper()

    /* Kafka producer saves record to the kafka_producer_record table before publishing them to kafka */
    fun getRecordsStoredInKafkaOutbox(topic: String, fnr: String): List<OppfolgingsHendelseDto> {
        return template.query("""
            SELECT * FROM kafka_producer_record
            where topic = :topic and key = :fnr
        """.trimIndent(), mapOf("topic" to topic, "fnr" to fnr.toByteArray())) { resultSet, row ->
            val json = resultSet.getBytes("value").toString(Charsets.UTF_8)
            objectMapper.readValue(json, OppfolgingsHendelseDto::class.java)
        }
    }

    fun getFilterhendelseRecordsStoredInKafkaOutbox(topic: String, key: String): List<FilterhendelseRecord> {
        return template.query("""
            SELECT * FROM kafka_producer_record
            where topic = :topic and key = :key
        """.trimIndent(), mapOf("topic" to topic, "key" to key.toByteArray())) { resultSet, row ->
            val json = resultSet.getBytes("value").toString(Charsets.UTF_8)
            objectMapper.readValue(json, FilterhendelseRecord::class.java)
        }
    }
}