package no.nav.veilarboppfolging.domain

import no.nav.veilarboppfolging.oppfolgingsbruker.utgang.KanIkkeAvslutteBegrunnelse

data class AvslutningStatusData(
    val kanAvslutte: Boolean,
    val underOppfolging: Boolean,
    val underKvp: Boolean,
    val harAktiveTiltaksdeltakelser: Boolean,
    val erDeltakerIUngdomsprogrammet: Boolean,
    val erArbeidssoeker: Boolean,
    val harAap: Boolean,
    val erSykmeldtUtenArbeidsgiver: Boolean,
    val begrunnelse: List<KanIkkeAvslutteBegrunnelse>
)