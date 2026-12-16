package no.nav.veilarboppfolging.client.veilarbarena;


import java.time.ZonedDateTime;

public record VeilarbArenaOppfolgingsBruker(
    String fodselsnr,
    String formidlingsgruppekode,
    ZonedDateTime iservFraDato,
    String navKontor,
    String kvalifiseringsgruppekode,
    String rettighetsgruppekode,
    String hovedmaalkode,
    String sikkerhetstiltakTypeKode,
    String frKode,
    Boolean harOppfolgingssak,
    Boolean sperretAnsatt,
    Boolean erDoed,
    ZonedDateTime doedFraDato,
    ZonedDateTime sistEndretDato
) {}
