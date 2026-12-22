package no.nav.veilarboppfolging.controller.v2


import no.nav.common.client.aktoroppslag.AktorOppslagClient
import no.nav.common.client.norg2.Norg2Client
import no.nav.common.types.identer.Fnr
import no.nav.veilarboppfolging.controller.v2.request.ArenaOppfolgingRequest
import no.nav.veilarboppfolging.oppfolgingsbruker.arena.OppfolgingEnhetMedVeilederResponse
import no.nav.veilarboppfolging.repository.ArbeidsoppfolgingskontorRepository
import no.nav.veilarboppfolging.service.AuthService
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException


@RestController
@RequestMapping("/api/v2/person")
class ArenaOppfolgingV2Controller(
    val authService: AuthService,
    val arbeidsoppfolgingskontorRepository: ArbeidsoppfolgingskontorRepository,
    val aktorOppslagClient: AktorOppslagClient,
) {
    val log = LoggerFactory.getLogger(ArenaOppfolgingV2Controller::class.java)

    @PostMapping("/hent-oppfolgingsstatus")
    fun getOppfolgingsstatus(@RequestBody arenaOppfolgingRequest: ArenaOppfolgingRequest): OppfolgingEnhetMedVeilederResponse {
        authService.sjekkLesetilgangMedFnr(arenaOppfolgingRequest.fnr)
        return getOppfolgingsstatus(arenaOppfolgingRequest.fnr)
    }

    private fun getOppfolgingsstatus(fnr: Fnr): OppfolgingEnhetMedVeilederResponse {
        val aktorId = aktorOppslagClient.hentAktorId(fnr)
        return runCatching {
            arbeidsoppfolgingskontorRepository.hentEnhet(aktorId)
                ?.let {
                    OppfolgingEnhetMedVeilederResponse(
                        OppfolgingEnhetMedVeilederResponse.Oppfolgingsenhet(null, it.get()),
                        null,null,null, null
                    )
                } ?: OppfolgingEnhetMedVeilederResponse(null, null, null, null, null)
        }
            .getOrElse {
                log.error("Kunne ikke hente ao-kontor", it)
                throw ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR)
            }
    }
}
