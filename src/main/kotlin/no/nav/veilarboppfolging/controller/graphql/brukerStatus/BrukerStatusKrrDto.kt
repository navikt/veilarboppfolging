package no.nav.veilarboppfolging.controller.graphql.brukerStatus

data class BrukerStatusKrrDto(
    val kanVarsles: Boolean,
    val registrertIKrr: Boolean,
    val reservertIKrr: Boolean
)
