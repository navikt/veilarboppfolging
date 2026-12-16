package no.nav.veilarboppfolging.controller.response

data class AvslutningsStatusDto(
    val kanAvslutte: Boolean,
    val underOppfolging: Boolean,
    val underKvp: Boolean,
    val harAktiveTiltaksdeltakelser: Boolean,
    val erDeltakerIUngdomsprogrammet: Boolean,
    val erArbeidssoeker: Boolean,
    val harAap: Boolean,
    val erSykmeldtUtenArbeidsgiver: Boolean,
)