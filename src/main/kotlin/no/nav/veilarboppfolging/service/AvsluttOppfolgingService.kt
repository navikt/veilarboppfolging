package no.nav.veilarboppfolging.service

import java.time.ZonedDateTime
import java.util.UUID
import kotlin.jvm.optionals.getOrNull
import no.nav.common.client.aktoroppslag.AktorOppslagClient
import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.Fnr
import no.nav.common.types.identer.NavIdent
import no.nav.veilarboppfolging.arbeidssokerperiode.AktivArbeidssokerperiodeRepository
import no.nav.veilarboppfolging.client.aap.AapClient
import no.nav.veilarboppfolging.client.tiltakshistorikk.TiltakshistorikkClient
import no.nav.veilarboppfolging.client.ungdomsprogram.UngdomsprogramClient
import no.nav.veilarboppfolging.domain.AvslutningStatusData
import no.nav.veilarboppfolging.eventsLogger.BigQueryClient
import no.nav.veilarboppfolging.kandidatForUtmelding.FjernKandidatForUtmeldingService
import no.nav.veilarboppfolging.oppfolgingsbruker.VeilederRegistrant
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.AdminAvregistrering
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.Avregistrering
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.AvslutningsInput
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KanAvsluttesInput
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneAvsluttes
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneAvsluttesOverstyring
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneAvsluttesResultat
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneAvsluttesResultat.Companion.kanAvsluttes
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KunneIkkeAvsluttes
import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.ManuellAvregistrering
import no.nav.veilarboppfolging.oppfolgingsperioderHendelser.hendelser.OppfolgingsAvsluttetHendelseDto.Companion.of
import no.nav.veilarboppfolging.repository.ArbeidsoppfolgingskontorRepository
import no.nav.veilarboppfolging.repository.OppfolgingsPeriodeRepository
import no.nav.veilarboppfolging.repository.OppfolgingsStatusRepository
import no.nav.veilarboppfolging.repository.entity.OppfolgingEntity
import no.nav.veilarboppfolging.repository.entity.OppfolgingsperiodeEntity
import no.nav.veilarboppfolging.sykmeldingstatus.SisteSykmeldingstatusRepository
import no.nav.veilarboppfolging.utils.DtoMappers
import no.nav.veilarboppfolging.utils.OppfolgingsperiodeUtils
import no.nav.veilarboppfolging.utils.SecureLog.secureLog
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate

@Service
class AvsluttOppfolgingService(
    val authService: AuthService,
    val oppfolgingsStatusRepository: OppfolgingsStatusRepository,
    val oppfolgingsPeriodeRepository: OppfolgingsPeriodeRepository,
    val kafkaProducerService: KafkaProducerService,
    val kvpService: KvpService,
    val tiltakshistorikkClient: TiltakshistorikkClient,
    val ungdomsprogramClient: UngdomsprogramClient,
    val aapClient: AapClient,
    val bigQueryClient: BigQueryClient,
    val transactor: TransactionTemplate,
    val arbeidsoppfolgingskontorRepository: ArbeidsoppfolgingskontorRepository,
    val fjernKandidatForUtmeldingService: FjernKandidatForUtmeldingService,
    val aktorOppslagClient: AktorOppslagClient,
    val aktivArbeidssokerperiodeRepository: AktivArbeidssokerperiodeRepository,
    val sisteSykmeldingstatusRepository: SisteSykmeldingstatusRepository,
) {

    val log = LoggerFactory.getLogger(this::class.java)

    fun avsluttOppfolgingHvisKanAvsluttes(avregistrering: Avregistrering): KunneAvsluttesResultat {
        val aktorId = avregistrering.aktorId
        val fnr = authService.getFnrOrThrow(aktorId)

        val oppfolging = oppfolgingsStatusRepository.hentOppfolging(aktorId).orElse(null)

        if (authService.erInternBruker()) {
            authService.sjekkSkriveTilgangMedFnr(fnr)
            oppfolging?.oppfolgingsEnhet
                ?.let { enhet -> authService.sjekkTilgangTilEnhet(enhet.get()) }
            secureLog.info(
                "Veileder: {} forsøker å avslutte oppfølging for fnr: {}",
                authService.innloggetBrukerIdent,
                fnr.get()
            )
        }
        else if (authService.erEksternBruker()) {
            authService.sjekkSkriveTilgangMedFnr(fnr)
        } else {
            secureLog.info("Forsøker å avslutte oppfølging for fnr: {} som systembruker", fnr.get())
        }

        val kanAvslutte: KunneAvsluttesResultat = samleDataSynkrontOgSjekkOmOppfolgingKanAvsluttes(avregistrering, fnr, oppfolging)
        when (kanAvslutte) {
            is KunneAvsluttes -> {
                secureLog.info(
                    "Avslutting av oppfølging utført av: {}, begrunnelse: {}, tilstand i Arena for aktorid {}",
                    avregistrering.avsluttetAv.getIdent(),
                    avregistrering.begrunnelse,
                    avregistrering.aktorId
                )
                avsluttOppfolgingForBruker(kanAvslutte)
            }
            is KunneIkkeAvsluttes -> {
                log.warn(
                    "Oppfølging ble ikke avsluttet likevel, avregistreringstype {}: begrunnelse {}",
                    avregistrering.getAvregistreringsType(),
                    kanAvslutte.begrunnelse
                )
            }
        }
        return kanAvslutte
    }

    fun hentAvslutningstatusForManuellAvslutning(fnr: Fnr): AvslutningStatusData {
        if (authService.erEksternBruker()) {
            authService.harEksternBrukerTilgang(fnr, AuthService.SikkerthetsNivå.Nivå3)
            return getAvslutningStatusForManuellAvslutning(fnr)
        } else {
            authService.sjekkLesetilgangMedFnr(fnr)
            return getAvslutningStatusForManuellAvslutning(fnr)
        }
    }

    private fun getAvslutningStatusForManuellAvslutning(fnr: Fnr): AvslutningStatusData {
        val aktorId = authService.getAktorIdOrThrow(fnr)

        val oppfolging = oppfolgingsStatusRepository.hentOppfolging(aktorId).orElse(null)

        val kanAvsluttes = samleDataSynkrontOgSjekkOmOppfolgingKanAvsluttes(
            ManuellAvregistrering(
                aktorId,
                VeilederRegistrant(NavIdent("12321")),
                "fordi"
            ), fnr, oppfolging
        )

        return AvslutningStatusData(
            kanAvslutte = kanAvsluttes is KunneAvsluttes,
            underOppfolging = kanAvsluttes.kanAvsluttesInput.erUnderOppfolging,
            underKvp = kanAvsluttes.kanAvsluttesInput.underKvp,
            harAktiveTiltaksdeltakelser = kanAvsluttes.kanAvsluttesInput.harAktiveTiltaksdeltakelser,
            erDeltakerIUngdomsprogrammet = kanAvsluttes.kanAvsluttesInput.erDeltakerIUngdomsprogrammet,
            erArbeidssoeker = kanAvsluttes.kanAvsluttesInput.erArbeidssoeker,
            harAap = kanAvsluttes.kanAvsluttesInput.harAap,
            erSykmeldtUtenArbeidsgiver = kanAvsluttes.kanAvsluttesInput.erSykmeldtUtenArbeidsgiver,
            begrunnelse = if (kanAvsluttes is KunneIkkeAvsluttes) kanAvsluttes.begrunnelse else emptyList()
        )
    }

    private fun avsluttOppfolgingForBruker(kanAvsluttesResultat: AvslutningsInput) {
        val avregistrering = kanAvsluttesResultat.avregistrering
        val fnr = authService.getFnrOrThrow(avregistrering.aktorId)
        val aktorId = avregistrering.aktorId
        transactor.executeWithoutResult { _ ->
            oppfolgingsPeriodeRepository.avsluttSistePeriodeOgAvsluttOppfolging(
                aktorId,
                avregistrering.avsluttetAv,
                avregistrering.begrunnelse,
                avregistrering.getAvregistreringsType()
            )
            val perioder: List<OppfolgingsperiodeEntity> = oppfolgingsPeriodeRepository.hentOppfolgingsperioder(aktorId)
            val sistePeriode = OppfolgingsperiodeUtils.hentSisteOppfolgingsperiode(perioder)

            val aktivEllerForlengetKandidat = fjernKandidatForUtmeldingService.hentSisteHendelseForAktivEllerForlengetKandidat(sistePeriode.uuid)

            arbeidsoppfolgingskontorRepository.slettNavKontor(sistePeriode.uuid)
            fjernKandidatForUtmeldingService.fjernKandidatForUtmelding(sistePeriode.uuid)
            fjernKandidatForUtmeldingService.fjernKandidatSomIkkeKanAvsluttes(sistePeriode.uuid)
            sisteSykmeldingstatusRepository.slettSisteSykmeldingstatus(sistePeriode.uuid)

            log.info("Oppfølgingsperiode avsluttet for bruker - publiserer endringer på oppfølgingsperiode-topics.")
            kafkaProducerService.publiserOppfolgingsperiode(DtoMappers.tilOppfolgingsperiodeDTO(sistePeriode))
            kafkaProducerService.publiserVeilederTilordnet(aktorId, null, null)
            kafkaProducerService.publiserEndringPaNyForVeileder(aktorId, false)
            kafkaProducerService.publiserEndringPaManuellStatus(aktorId, false)
            kafkaProducerService.publiserOppfolgingsAvsluttet(of(avregistrering, sistePeriode, fnr))
            kafkaProducerService.publiserSkjulAoMinSideMicrofrontend(aktorId, fnr)

            // oppfolgingsperiodeEndretService.oppdaterSisteOppfolgingsperiodeV2MedAvsluttetStatus(sistePeriode); // TODO I en overgangsperiode lytter vi heller på tombstone fra ao-oppfolgingskontor
            bigQueryClient.loggAvsluttOppfolgingsperiode(
                oppfolgingPeriodeId = sistePeriode.uuid,
                avregistrering = avregistrering,
                kandidatForUtmeldingHendelseType = aktivEllerForlengetKandidat?.type,
            )
        }
    }

    private fun samleDataSynkrontOgSjekkOmOppfolgingKanAvsluttes(
        avregistrering: Avregistrering,
        fnr: Fnr,
        oppfolging: OppfolgingEntity?
    ): KunneAvsluttesResultat {
        val harAktiveTiltaksdeltakelser = harAktiveTiltaksdeltakelser(fnr)
        val erDeltakerIUngdomsprogrammet = erDeltakerIUngdomsprogrammet(fnr)
        val erArbeidssoeker = erArbeidssoeker(avregistrering.aktorId)
        val harAap = harAap(fnr)
        val underKvp = kvpService.erUnderKvp(avregistrering.aktorId)
        val oppfolgingsperiodeId = if (oppfolging?.underOppfolging == true) {
            oppfolgingsPeriodeRepository.hentGjeldendeOppfolgingsperiode(avregistrering.aktorId)?.getOrNull()?.uuid
                ?: throw IllegalStateException("Fant ikke gjeldende oppfølgingsperiode for bruker som er under oppfølging")
        } else {
            null
        }
        val erSykmeldtUtenArbeidsgiver = oppfolgingsperiodeId?.let {
            sisteSykmeldingstatusRepository.hentSisteSykmeldingstatus(it)?.erSykmeldtUtenArbeidsgiver()
        } ?: false
        val erOppfolgingForlenget = oppfolgingsperiodeId != null && fjernKandidatForUtmeldingService.erOppfolgingForlenget(oppfolgingsperiodeId)
        return kanAvsluttes(
            avregistrering,
            KanAvsluttesInput(
                erUnderOppfolging = oppfolging?.underOppfolging ?: false,
                harAktiveTiltaksdeltakelser = harAktiveTiltaksdeltakelser,
                erDeltakerIUngdomsprogrammet = erDeltakerIUngdomsprogrammet,
                erArbeidssoeker = erArbeidssoeker,
                harAap = harAap,
                underKvp = underKvp,
                erSykmeldtUtenArbeidsgiver = erSykmeldtUtenArbeidsgiver,
                erOppfolgingForlenget = erOppfolgingForlenget,
            )
        )
    }

    fun adminAvsluttSpesifikkOppfolgingsperiode(
        aktorId: AktorId,
        veilederId: String,
        begrunnelse: String,
        uuid: String?
    ) {
        if (uuid == null) {
            log.info("oppfolgingsperiodeUUID er null")
            return
        }

        try {
            val oppfolgingsperiodeUUID = UUID.fromString(uuid)
            adminAvsluttValgtOppfolgingsperiode(
                AdminAvregistrering(
                    aktorId,
                    VeilederRegistrant(NavIdent(veilederId)),
                    begrunnelse,
                    oppfolgingsperiodeUUID
                )
            )
        } catch (e: IllegalArgumentException) {
            log.warn("Invalid UUID format for oppfolgingsperiodeUUID: {}", uuid, e)
        }
    }

    private fun adminAvsluttValgtOppfolgingsperiode(avregistrering: AdminAvregistrering) {
        val oppfolgingsperiodeUUID = avregistrering.oppfolgingsperiodeUUID
        val gjeldendePerioder = oppfolgingsPeriodeRepository.hentOppfolgingsperioder(avregistrering.aktorId)
            .filter { p -> p.sluttDato == null }
        val sisteGjeldendePeriode = OppfolgingsperiodeUtils.hentSisteOppfolgingsperiode(gjeldendePerioder)
        val valgtGjeldendePeriode = gjeldendePerioder.firstOrNull { p -> p.uuid == oppfolgingsperiodeUUID }

        if (valgtGjeldendePeriode == null) {
            log.warn(
                "Fant ikke oppfølgingsperiode med UUID: {}. (eller den er allerede avsluttet)",
                oppfolgingsperiodeUUID
            )
            return
        }

        val erSisteGjeldendePeriode = valgtGjeldendePeriode.uuid == sisteGjeldendePeriode.uuid
        val erEnesteGjeldendePeriode = gjeldendePerioder.size == 1

        if (erSisteGjeldendePeriode && erEnesteGjeldendePeriode) {
            log.info("Valgt oppfølgingsperiode er siste og eneste. Avslutter oppfølging.")
            adminAvsluttOppfolgingForBruker(avregistrering)
            return
        }

        // OBS: Avslutter en periode som ikke er siste periode eller er en av flere gjeldende (dårlig data),
        // Person beholder underoppfolging i oppfolgingstatus, sender bare perioden på oppfolgingsperiode v1
        // kafka topic og gjør ikke andre opprydninger. Publiserer ikke på siste-oppfolgingsperiode-v3
        val sluttDato = if (erSisteGjeldendePeriode) ZonedDateTime.now() else sisteGjeldendePeriode.startDato
        val avsluttetOppfolgingsperiode = oppfolgingsPeriodeRepository.avsluttOppfolgingsperiode(
            oppfolgingsperiodeUUID,
            avregistrering.veileder,
            avregistrering.begrunnelse,
            sluttDato,
            avregistrering.getAvregistreringsType()
        )

        log.info(
            "Oppfølgingsperiode med UUID: {} avsluttet for bruker - publiserer endringer på oppfølgingsperiode-topics.",
            oppfolgingsperiodeUUID
        )
        kafkaProducerService.publiserValgtOppfolgingsperiode(
            DtoMappers.tilOppfolgingsperiodeDTO(
                avsluttetOppfolgingsperiode
            )
        )
        bigQueryClient.loggAvsluttOppfolgingsperiode(oppfolgingsperiodeUUID!!, avregistrering, null, null)
    }

    fun adminAvsluttOppfolgingForBruker(avregistrering: AdminAvregistrering) {
        avsluttOppfolgingForBruker(KunneAvsluttesOverstyring(avregistrering))
    }

    fun harAktiveTiltaksdeltakelser(fnr: Fnr): Boolean {
        val identer = aktorOppslagClient.hentIdenter(fnr)
            .let { it.historiskeFnr + listOf(it.fnr) }
        return tiltakshistorikkClient.harAktiveTiltaksdeltakelser(identer)
    }
    fun erDeltakerIUngdomsprogrammet(fnr: Fnr) = ungdomsprogramClient.erDeltakerIUngdomsprogrammet(fnr)
    fun erArbeidssoeker(aktorId: AktorId) = aktivArbeidssokerperiodeRepository.erArbeidssoker(aktorId)
    fun harAap(fnr: Fnr) = aapClient.harAap(fnr.get())
}
