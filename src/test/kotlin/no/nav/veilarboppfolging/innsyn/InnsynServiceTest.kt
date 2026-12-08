package no.nav.veilarboppfolging.innsyn

import java.time.LocalDate
import java.util.UUID
import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.Fnr
import no.nav.veilarboppfolging.LocalDatabaseSingleton
import no.nav.veilarboppfolging.test.DbTestUtils
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class InnsynServiceTest {
    private val jdbcTemplate = LocalDatabaseSingleton.jdbcTemplate
    private val innsynService = InnsynService(InnsynRepository(jdbcTemplate))

    private val aktorId = AktorId.of("1234567890123")
    private val annenAktorId = AktorId.of("9999999999999")
    private val fnr = Fnr.of("12345678901")
    private val gammelPeriode = UUID.randomUUID().toString()
    private val nyPeriode = UUID.randomUUID().toString()

    @BeforeEach
    fun setUp() {
        DbTestUtils.cleanupTestDb()
        jdbcTemplate.update("delete from ao_kontor")
        jdbcTemplate.update("delete from aktive_arbeidssokerperioder")
        lagrePeriode(aktorId, gammelPeriode, "2020-01-01", "2020-12-31")
        lagrePeriode(aktorId, nyPeriode, "2024-01-01", null)
        lagrePeriode(annenAktorId, UUID.randomUUID().toString(), "2024-01-01", null)
        lagreMal(aktorId, "gammelt mål", "2020-06-01")
        lagreMal(aktorId, "nytt mål", "2024-06-01")
        lagreMal(annenAktorId, "andres mål", "2024-06-01")
        jdbcTemplate.update(
            "insert into ao_kontor (ident, aktor_id, oppfolgingsperiode_id, kontor_id) values (?, ?, ?::uuid, ?)",
            fnr.get(), aktorId.get(), gammelPeriode, "0101",
        )
        jdbcTemplate.update(
            "insert into kandidater_for_utmelding_hendelser (utmeldingshendelse_id, hendelse, hendelse_data, utfort_av, utfort_av_type, kilde, oppfolgingsperiode_uuid, hendelse_tidspunkt) values (?, 'TEST', '{\"a\": 1}'::jsonb, 'Z1', 'NAV', 'TEST', ?, now())",
            UUID.randomUUID(), nyPeriode,
        )
    }

    @Test
    fun `henter alle tabeller med kolonnenavn og alle rader for aktor uten datofilter`() {
        val uttrekk = innsynService.hentBrukerdata(fnr, aktorId, null, null)

        assertThat(uttrekk.ident).isEqualTo(fnr.get())
        assertThat(uttrekk.tabeller.map { it.navn }).containsExactlyElementsOf(InnsynTabell.entries.map { it.navn })
        assertThat(uttrekk.tabeller).allSatisfy { assertThat(it.kolonner).isNotEmpty }
        assertThat(uttrekk.tabell("oppfolgingsperiode").rader).hasSize(2)
        assertThat(uttrekk.tabell("mal").verdier("mal")).containsExactlyInAnyOrder("gammelt mål", "nytt mål")
        assertThat(uttrekk.tabell("ao_kontor").verdier("kontor_id")).containsExactly("0101")
        assertThat(uttrekk.tabell("kandidater_for_utmelding_hendelser").rader.single()
            .get(uttrekk.tabell("kandidater_for_utmelding_hendelser").kolonner.indexOf("hendelse_data"))
            .get("a").asInt()).isEqualTo(1)
    }

    @Test
    fun `henter kun data for perioder som overlapper fraDato-tilDato`() {
        val uttrekk = innsynService.hentBrukerdata(fnr, aktorId, LocalDate.parse("2020-03-01"), LocalDate.parse("2021-01-01"))

        assertThat(uttrekk.tabell("oppfolgingsperiode").verdier("uuid")).containsExactly(gammelPeriode)
        assertThat(uttrekk.tabell("mal").verdier("mal")).containsExactly("gammelt mål")
        assertThat(uttrekk.tabell("ao_kontor").rader).hasSize(1)
        assertThat(uttrekk.tabell("kandidater_for_utmelding_hendelser").rader).isEmpty()
        assertThat(uttrekk.tabell("kandidater_for_utmelding_hendelser").kolonner).contains("hendelse_data")
    }

    @Test
    fun `henter perioder som fortsatt er aktive naar bare fraDato er satt`() {
        val uttrekk = innsynService.hentBrukerdata(fnr, aktorId, LocalDate.parse("2025-01-01"), null)

        assertThat(uttrekk.tabell("oppfolgingsperiode").verdier("uuid")).containsExactly(nyPeriode)
        assertThat(uttrekk.tabell("mal").verdier("mal")).containsExactly("nytt mål")
        assertThat(uttrekk.tabell("ao_kontor").rader).isEmpty()
    }

    @Test
    fun `henter ingenting naar ingen perioder overlapper`() {
        val uttrekk = innsynService.hentBrukerdata(fnr, aktorId, LocalDate.parse("2022-01-01"), LocalDate.parse("2022-12-31"))

        assertThat(uttrekk.tabeller).allSatisfy { assertThat(it.rader).isEmpty() }
    }

    @Test
    fun `feiler naar fraDato er etter tilDato`() {
        assertThatThrownBy { innsynService.hentBrukerdata(fnr, aktorId, LocalDate.parse("2022-01-02"), LocalDate.parse("2022-01-01")) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun BrukerdataUttrekk.tabell(navn: String) = tabeller.single { it.navn == navn }

    private fun TabellUttrekk.verdier(kolonne: String) = rader.map { it.get(kolonner.indexOf(kolonne)).asString().trim() }

    private fun lagrePeriode(aktorId: AktorId, uuid: String, start: String, slutt: String?) {
        jdbcTemplate.update(
            "insert into oppfolgingstatus (aktor_id, under_oppfolging, oppdatert) values (?, 1, now()) on conflict do nothing",
            aktorId.get(),
        )
        jdbcTemplate.update(
            "insert into oppfolgingsperiode (aktor_id, uuid, startdato, sluttdato, oppdatert) values (?, ?, ?::timestamp, ?::timestamp, now())",
            aktorId.get(), uuid, start, slutt,
        )
    }

    private fun lagreMal(aktorId: AktorId, mal: String, dato: String) {
        jdbcTemplate.update(
            "insert into mal (id, aktor_id, mal, endret_av, dato) values (nextval('mal_seq'), ?, ?, 'BRUKER', ?::timestamp)",
            aktorId.get(), mal, dato,
        )
    }
}
