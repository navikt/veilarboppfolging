package no.nav.veilarboppfolging.innsyn

import java.time.LocalDate
import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.Fnr
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

@Service
class InnsynService(
    private val innsynRepository: InnsynRepository,
) {
    /**
     * Henter alle kolonner fra tabellene i [InnsynTabell] for [aktorId]. Er [fraDato] og/eller [tilDato] satt,
     * hentes kun data for oppfølgingsperioder som overlapper tidsrommet. Alt leses i samme snapshot.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun hentBrukerdata(
        fnr: Fnr,
        aktorId: AktorId,
        fraDato: LocalDate?,
        tilDato: LocalDate?,
    ): BrukerdataUttrekk {
        val tidsrom = if (fraDato != null || tilDato != null) Tidsrom(fraDato, tilDato) else null
        return BrukerdataUttrekk(
            ident = fnr.get(),
            tabeller = InnsynTabell.entries.map { innsynRepository.hentTabell(it, aktorId, tidsrom) },
        )
    }
}
