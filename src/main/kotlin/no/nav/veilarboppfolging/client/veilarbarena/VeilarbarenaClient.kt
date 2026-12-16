package no.nav.veilarboppfolging.client.veilarbarena

import no.nav.common.health.HealthCheck
import no.nav.common.types.identer.Fnr

interface VeilarbarenaClient : HealthCheck {
    fun hentOppfolgingsbruker(fnr: Fnr): ArenaOppfolginsBrukerOppslagResult
    fun registrerIkkeArbeidsoker(fnr: Fnr): RegistrerIArenaResult
    fun adminRegistrerIkkeArbeidsoker(fnr: Fnr): RegistrerIArenaResult
}
