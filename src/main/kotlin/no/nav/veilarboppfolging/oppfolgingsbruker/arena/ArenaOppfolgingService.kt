package no.nav.veilarboppfolging.oppfolgingsbruker.arena

import no.nav.common.types.identer.Fnr
import no.nav.veilarboppfolging.client.veilarbarena.RegistrerIArenaResult
import no.nav.veilarboppfolging.client.veilarbarena.VeilarbarenaClient
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class ArenaOppfolgingService @Autowired constructor(
    private val veilarbarenaClient: VeilarbarenaClient,
) {
    private val log = LoggerFactory.getLogger(ArenaOppfolgingService::class.java)

    fun registrerIkkeArbeidssoker(fnr: Fnr): RegistrerIArenaResult {
        return veilarbarenaClient.registrerIkkeArbeidsoker(fnr)
    }

    fun adminRegistrerIkkeArbeidssoker(fnr: Fnr): RegistrerIArenaResult {
        return veilarbarenaClient.adminRegistrerIkkeArbeidsoker(fnr)
    }
}
