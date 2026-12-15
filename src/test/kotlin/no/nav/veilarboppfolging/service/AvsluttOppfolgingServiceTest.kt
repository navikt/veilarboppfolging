package no.nav.veilarboppfolging.service

import java.time.LocalDate
import no.nav.common.client.aktoroppslag.AktorOppslagClient
import no.nav.common.client.aktoroppslag.BrukerIdenter
import no.nav.common.types.identer.NavIdent
import no.nav.veilarboppfolging.client.aap.AapClient
import no.nav.veilarboppfolging.client.tiltakshistorikk.TiltakshistorikkClient
import no.nav.veilarboppfolging.client.ungdomsprogram.UngdomsprogramClient
import no.nav.veilarboppfolging.eventsLogger.BigQueryClient
import no.nav.veilarboppfolging.kandidatForUtmelding.FjernKandidatForUtmeldingService
import no.nav.veilarboppfolging.oppfolgingsbruker.BrukerRegistrant
import no.nav.veilarboppfolging.oppfolgingsbruker.VeilederRegistrant
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.ArenaOppfolgingService
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.ArenaOppfolgingTilstandOppslagResult
import no.nav.veilarboppfolging.oppfolgingsbruker.inngang.OppfolgingsRegistrering
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneAvsluttes
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneIkkeAvsluttes
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.ManuellAvregistrering
import no.nav.veilarboppfolging.repository.ArbeidsoppfolgingskontorRepository
import no.nav.veilarboppfolging.repository.OppfolgingsPeriodeRepository
import no.nav.veilarboppfolging.repository.OppfolgingsStatusRepository
import no.nav.veilarboppfolging.repository.entity.OppfolgingEntity
import no.nav.veilarboppfolging.repository.entity.OppfolgingsperiodeEntity
import no.nav.veilarboppfolging.test.TestData.TEST_AKTOR_ID
import no.nav.veilarboppfolging.test.TestData.TEST_FNR
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf
import org.mockito.Mockito
import org.mockito.Mockito.`when`
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.springframework.transaction.support.TransactionTemplate
import java.time.ZonedDateTime
import java.util.*
import kotlin.test.assertTrue
import no.nav.pto_schema.enums.arena.Formidlingsgruppe
import no.nav.pto_schema.enums.arena.Kvalifiseringsgruppe
import no.nav.veilarboppfolging.arbeidssokerperiode.AktivArbeidssokerperiodeRepository
import no.nav.veilarboppfolging.client.uforetrygd.UforetrygdClient
import no.nav.veilarboppfolging.client.veilarbarena.ArenaOppfolgingTilstand
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.LocalArenaOppfolging
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KandidatUtmeldtEtter28Dager
import no.nav.veilarboppfolging.sykmeldingstatus.SisteSykmeldingstatus
import no.nav.veilarboppfolging.sykmeldingstatus.SisteSykmeldingstatusRepository

class AvsluttOppfolgingServiceTest {
    private val authService: AuthService = Mockito.mock(AuthService::class.java)
    private val startOppfolgingService: StartOppfolgingService = Mockito.mock(StartOppfolgingService::class.java)
    private val arenaOppfolgingService: ArenaOppfolgingService = Mockito.mock(ArenaOppfolgingService::class.java)
    private val kvpService: KvpService = Mockito.mock(KvpService::class.java)
    private val oppfolgingsStatusRepository: OppfolgingsStatusRepository = Mockito.mock(OppfolgingsStatusRepository::class.java)
    private val oppfolgingsPeriodeRepository: OppfolgingsPeriodeRepository = Mockito.mock(OppfolgingsPeriodeRepository::class.java)
    private val kafkaProducerService: KafkaProducerService = Mockito.mock(KafkaProducerService::class.java)
    private val tiltakshistorikkClient: TiltakshistorikkClient = Mockito.mock(TiltakshistorikkClient::class.java)
    private val ungdomsprogramClient: UngdomsprogramClient = Mockito.mock(UngdomsprogramClient::class.java)
    private val aapClient: AapClient = Mockito.mock(AapClient::class.java)
    private val aktivArbeidssokerperiodeRepository: AktivArbeidssokerperiodeRepository = Mockito.mock(AktivArbeidssokerperiodeRepository::class.java)
    private val bigQueryClient: BigQueryClient = Mockito.mock(BigQueryClient::class.java)
    private val transactionTemplate: TransactionTemplate = Mockito.mock(TransactionTemplate::class.java)
    private val arbeidsoppfolgingskontorRepository: ArbeidsoppfolgingskontorRepository = Mockito.mock(ArbeidsoppfolgingskontorRepository::class.java)
    private val fjernKandidatForUtmeldingService: FjernKandidatForUtmeldingService = Mockito.mock(FjernKandidatForUtmeldingService::class.java)
    private val aktorOppslagClient: AktorOppslagClient = Mockito.mock(AktorOppslagClient::class.java)
    private val sisteSykmeldingstatusRepository: SisteSykmeldingstatusRepository = Mockito.mock(SisteSykmeldingstatusRepository::class.java)
    private val uforetrygdClient: UforetrygdClient = Mockito.mock(UforetrygdClient::class.java)

    private fun <T> any(type: Class<T>): T = Mockito.any<T>(type)

    private val avsluttOppfolgingService: AvsluttOppfolgingService = AvsluttOppfolgingService(
        authService, oppfolgingsStatusRepository, oppfolgingsPeriodeRepository,
        arenaOppfolgingService, kafkaProducerService, kvpService, tiltakshistorikkClient,
        ungdomsprogramClient,
        aapClient = aapClient,
        bigQueryClient = bigQueryClient,
        transactor = transactionTemplate,
        arbeidsoppfolgingskontorRepository = arbeidsoppfolgingskontorRepository,
        fjernKandidatForUtmeldingService = fjernKandidatForUtmeldingService,
        aktorOppslagClient = aktorOppslagClient,
        aktivArbeidssokerperiodeRepository = aktivArbeidssokerperiodeRepository,
        sisteSykmeldingstatusRepository = sisteSykmeldingstatusRepository,
        uforetrygdClient = uforetrygdClient,
    )

    private val oppfolgingsperiodeId = UUID.randomUUID()

    private fun kandidatUtmeldtAvregistrering(): KandidatUtmeldtEtter28Dager {
        return KandidatUtmeldtEtter28Dager(aktorId = TEST_AKTOR_ID)
    }

    private fun brukerErUnderOppfolgingLokalt() {
        `when`(arenaOppfolgingService.hentArenaOppfolgingTilstand(TEST_FNR))
            .thenReturn(ArenaOppfolgingTilstandOppslagResult.Success(ArenaOppfolgingTilstand.fraLocalArenaOppfolging(LocalArenaOppfolging(
                hovedmaal = null,
                kvalifiseringsgruppe = Kvalifiseringsgruppe.VURDU,
                formidlingsgruppe = Formidlingsgruppe.IARBS,
                iservFraDato = null,
            ))))
        `when`(oppfolgingsStatusRepository.hentOppfolging(TEST_AKTOR_ID))
            .thenReturn(Optional.of(OppfolgingEntity(
                null,
                null,
                true,
                null,
                null,
                null,
                null,
                Optional.of(LocalArenaOppfolging(
                    hovedmaal = null,
                    kvalifiseringsgruppe = Kvalifiseringsgruppe.VURDU,
                    formidlingsgruppe = Formidlingsgruppe.IARBS,
                    iservFraDato = null,
                )),
            )))
        `when`(oppfolgingsPeriodeRepository.hentGjeldendeOppfolgingsperiode(TEST_AKTOR_ID))
            .thenReturn(Optional.of(OppfolgingsperiodeEntity(
                oppfolgingsperiodeId,
                TEST_AKTOR_ID.get(),
                null,
                ZonedDateTime.now(),
                null,
                null,
                emptyList(),
            )))
    }

    @BeforeEach
    fun beforeEach() {
        `when`(authService.getAktorIdOrThrow(TEST_FNR)).thenReturn(TEST_AKTOR_ID)
        `when`(authService.getFnrOrThrow(TEST_AKTOR_ID)).thenReturn(TEST_FNR)
    }

    @Test
    fun `skal ikke avslutte oppfolging pa bruker som er under kvp`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(true)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(false)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = kandidatUtmeldtAvregistrering()

        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        verify(startOppfolgingService, never()).startOppfolgingHvisIkkeAlleredeStartet(
            any(OppfolgingsRegistrering::class.java)
        )
        assertInstanceOf<KunneIkkeAvsluttes>(result)
    }

    @Test
    fun `skal ikke avslutte oppfolging pa bruker som har aktive tiltaksdeltakelser`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(true)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(false)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = kandidatUtmeldtAvregistrering()

        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        verify(startOppfolgingService, never()).startOppfolgingHvisIkkeAlleredeStartet(any())
        assertInstanceOf<KunneIkkeAvsluttes>(result)
    }

    @Test
    fun `skal ikke avslutte oppfolging pa bruker som er deltaker i ungdomsprogrammet`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(true)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(false)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)
        val avregistrering = kandidatUtmeldtAvregistrering()

        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneIkkeAvsluttes>(result)
    }

    @Test
    fun `skal ikke avslutte oppfolging pa bruker som er arbeidssoeker`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(true)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = kandidatUtmeldtAvregistrering()

        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        verify(startOppfolgingService, never()).startOppfolgingHvisIkkeAlleredeStartet(any())
        assertInstanceOf<KunneIkkeAvsluttes>(result)
    }

    @Test
    fun `skal ikke avslutte oppfolging pa bruker som har forlenget oppfolging`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(false)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(true)

        val avregistrering = kandidatUtmeldtAvregistrering()

        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        verify(startOppfolgingService, never()).startOppfolgingHvisIkkeAlleredeStartet(any())
        assertInstanceOf<KunneIkkeAvsluttes>(result)
    }

    @Test
    fun `skal avslutte oppfolging pa bruker som er kandidat med forlenget oppfolging hvis det er en manuell avregistrering`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(false)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(true)

        val avregistrering = ManuellAvregistrering(
            TEST_AKTOR_ID,
            registrant = VeilederRegistrant(NavIdent("Z123456")),
            begrunnelse = "Ferdig med oppfølging"
        )
        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneAvsluttes>(result)
    }

    @Test
    fun `veileder kan ikke avslutte oppfolging pa bruker som har AAP`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(true)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = ManuellAvregistrering(
            TEST_AKTOR_ID,
            registrant = VeilederRegistrant(NavIdent("Z123456")),
            begrunnelse = "Ferdig med oppfølging"
        )
        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneIkkeAvsluttes>(result)
    }

    @Test
    fun `veileder kan avslutte oppfolging pa bruker som har AAP hvis bruker har uføretrygd`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(true)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(true)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = ManuellAvregistrering(
            TEST_AKTOR_ID,
            registrant = VeilederRegistrant(NavIdent("Z123456")),
            begrunnelse = "Ferdig med oppfølging"
        )
        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneAvsluttes>(result)
        assertTrue(result.kanAvsluttesInput.harUforetrygd)
        assertTrue(result.kanAvsluttesInput.harAap)
    }

    @Test
    fun `system kan ikke avslutte oppfolging pa bruker som har AAP selv om bruker har uføretrygd`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(true)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(null)
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(true)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = kandidatUtmeldtAvregistrering()

        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneIkkeAvsluttes>(result)
        assertTrue(result.kanAvsluttesInput.harUforetrygd)
        assertTrue(result.kanAvsluttesInput.harAap)
    }

    @Test
    fun `veileder kan ikke avslutte oppfolging pa bruker som er sykmeldt uten arbgiver`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(false)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(SisteSykmeldingstatus(
            oppfolgingsperiodeId = oppfolgingsperiodeId,
            fnr = TEST_FNR.get(),
            startdato = LocalDate.now().minusDays(10),
            sluttdato = LocalDate.now().plusDays(10),
            harArbeidsgiver = false,
        ))
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(false)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = ManuellAvregistrering(
            TEST_AKTOR_ID,
            registrant = VeilederRegistrant(NavIdent("Z123456")),
            begrunnelse = "Ferdig med oppfølging"
        )
        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneIkkeAvsluttes>(result)
    }

    @Test
    fun `veileder kan avslutte oppfolging pa bruker som er sykmeldt uten arbgiver`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(kvpService.erUnderKvp(TEST_AKTOR_ID)).thenReturn(false)
        `when`(tiltakshistorikkClient.harAktiveTiltaksdeltakelser(listOf(TEST_FNR))).thenReturn(false)
        `when`(ungdomsprogramClient.erDeltakerIUngdomsprogrammet(TEST_FNR)).thenReturn(false)
        `when`(aktivArbeidssokerperiodeRepository.erArbeidssoker(TEST_AKTOR_ID)).thenReturn(false)
        `when`(aapClient.harAap(TEST_FNR.get())).thenReturn(false)
        `when`(sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(oppfolgingsperiodeId)).thenReturn(SisteSykmeldingstatus(
            oppfolgingsperiodeId = oppfolgingsperiodeId,
            fnr = TEST_FNR.get(),
            startdato = LocalDate.now().minusDays(10),
            sluttdato = LocalDate.now().plusDays(10),
            harArbeidsgiver = false,
        ))
        `when`(uforetrygdClient.harUforetrygd(TEST_FNR)).thenReturn(true)
        `when`(fjernKandidatForUtmeldingService.erOppfolgingForlenget(any())).thenReturn(false)

        val avregistrering = ManuellAvregistrering(
            TEST_AKTOR_ID,
            registrant = VeilederRegistrant(NavIdent("Z123456")),
            begrunnelse = "Ferdig med oppfølging"
        )
        val result = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneAvsluttes>(result)
        assertTrue(result.kanAvsluttesInput.harUforetrygd)
        assertTrue(result.kanAvsluttesInput.erSykmeldtUtenArbeidsgiver)
    }

    @Test
    fun `innbygger kan avslutte egen oppfolging gjennom eksisterende flyt`() {
        brukerErUnderOppfolgingLokalt()
        mockBrukerIdenter()
        `when`(authService.erEksternBruker()).thenReturn(true)
        `when`(arenaOppfolgingService.hentArenaOppfolgingTilstand(TEST_FNR))
            .thenReturn(ArenaOppfolgingTilstandOppslagResult.NotFound())
        val avregistrering = ManuellAvregistrering(TEST_AKTOR_ID, BrukerRegistrant(TEST_FNR), "")

        val resultat = avsluttOppfolgingService.avsluttOppfolgingHvisKanAvsluttes(avregistrering)

        assertInstanceOf<KunneAvsluttes>(resultat)
        verify(authService).sjekkSkriveTilgangMedFnr(TEST_FNR)
    }

    private fun mockBrukerIdenter() {
        `when`(aktorOppslagClient.hentIdenter(TEST_FNR)).thenReturn(
            BrukerIdenter(
                TEST_FNR,
                TEST_AKTOR_ID,
                listOf(),
                listOf()
            )
        )
    }
}