package no.nav.veilarboppfolging.client.veilarbarena

import no.nav.veilarboppfolging.oppfolgingsbruker.arena.LocalArenaOppfolging
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.*
import java.util.function.Function


/**
 * Felles struktur for data som kan hentes både fra Arena og veilarbarena
 */
class ArenaOppfolgingTilstand(
    val formidlingsgruppe: String?,
    val servicegruppe: String?,
    var inaktiveringsdato: LocalDate?
) {
}
