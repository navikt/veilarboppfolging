package no.nav.veilarboppfolging.controller.admin.v1

import java.time.LocalDate

data class InnsynRequest(
    val fnr: String,
    val fraDato: LocalDate?,
    val tilDato: LocalDate?,
)
