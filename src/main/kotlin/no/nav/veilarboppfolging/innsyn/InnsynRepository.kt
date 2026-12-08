package no.nav.veilarboppfolging.innsyn

import java.math.BigDecimal
import java.sql.ResultSet
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import no.nav.common.types.identer.AktorId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.ResultSetExtractor
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ArrayNode
import tools.jackson.databind.node.JsonNodeFactory

/**
 * Henter rådata (alle kolonner) for innsyn. Hver tabell hentes med én spørring som filtreres i databasen,
 * og radene strømmes direkte over i JSON-noder for å unngå mellomliggende objekter.
 */
@Repository
class InnsynRepository(jdbcTemplate: JdbcTemplate) {

    private val db = NamedParameterJdbcTemplate(
        JdbcTemplate(requireNotNull(jdbcTemplate.dataSource)).apply { fetchSize = FETCH_SIZE }
    )

    /**
     * Henter alle rader og kolonnenavn fra [tabell] for [aktorId].
     * Når [tidsrom] er satt, hentes kun data som hører til oppfølgingsperioder som overlapper tidsrommet.
     */
    fun hentTabell(tabell: InnsynTabell, aktorId: AktorId, tidsrom: Tidsrom?): TabellUttrekk {
        val params = mapOf(
            "aktorId" to aktorId.get(),
            "fra" to tidsrom?.fra?.atStartOfDay(),
            "tilEksklusiv" to tidsrom?.til?.plusDays(1)?.atStartOfDay(),
        )
        val sql = """
            with perioder as (
                select uuid, startdato, sluttdato
                from oppfolgingsperiode
                where aktor_id = :aktorId ${periodefilter(tidsrom)}
            )
            select t.* from ${tabell.navn} t
            where ${tabell.avgrensning.tilSql(tidsrom != null)}
        """.trimIndent()

        return requireNotNull(db.query(sql, params, tilTabellUttrekk(tabell.navn)))
    }

    private fun periodefilter(tidsrom: Tidsrom?): String = listOfNotNull(
        tidsrom?.fra?.let { "and (sluttdato is null or sluttdato >= :fra)" },
        tidsrom?.til?.let { "and startdato < :tilEksklusiv" },
    ).joinToString(" ")

    private fun tilTabellUttrekk(tabellnavn: String) = ResultSetExtractor { rs ->
        val metadata = rs.metaData
        val kolonner = (1..metadata.columnCount).map { metadata.getColumnName(it) }
        val typenavn = (1..metadata.columnCount).map { metadata.getColumnTypeName(it) }
        val rader = buildList {
            while (rs.next()) {
                val rad = JsonNodeFactory.instance.arrayNode(kolonner.size)
                typenavn.forEachIndexed { indeks, type -> rad.leggTilVerdi(rs, indeks + 1, type) }
                add(rad)
            }
        }
        TabellUttrekk(navn = tabellnavn, kolonner = kolonner, rader = rader)
    }

    private fun ArrayNode.leggTilVerdi(rs: ResultSet, kolonne: Int, typenavn: String) {
        when (typenavn) {
            "timestamp" -> leggTilTekst(rs.getObject(kolonne, LocalDateTime::class.java))
            "timestamptz" -> leggTilTekst(rs.getObject(kolonne, OffsetDateTime::class.java))
            "date" -> leggTilTekst(rs.getObject(kolonne, LocalDate::class.java))
            "json", "jsonb" -> rs.getString(kolonne)?.let { add(jsonMapper.readTree(it)) } ?: addNull()
            else -> when (val verdi = rs.getObject(kolonne)) {
                null -> addNull()
                is String -> add(verdi)
                is Int -> add(verdi)
                is Long -> add(verdi)
                is BigDecimal -> add(verdi)
                is Boolean -> add(verdi)
                else -> add(verdi.toString())
            }
        }
    }

    private fun ArrayNode.leggTilTekst(verdi: Any?) {
        if (verdi == null) addNull() else add(verdi.toString())
    }

    companion object {
        private const val FETCH_SIZE = 1000
        private val jsonMapper: JsonMapper = JsonMapper.builder().build()
    }
}

/** Datoavgrensning for innsyn. Både [fra] og [til] er inklusive. */
data class Tidsrom(val fra: LocalDate?, val til: LocalDate?) {
    init {
        require(fra == null || til == null || !fra.isAfter(til)) { "fraDato kan ikke være etter tilDato" }
    }
}

/** Hvordan radene i en tabell knyttes til bruker og oppfølgingsperioder. Alias `t` = tabellen, `p` = periode. */
sealed interface Avgrensning {
    fun tilSql(medTidsrom: Boolean): String

    /** Tabellen refererer til oppfølgingsperioden direkte via [kolonne]. */
    data class Oppfolgingsperiode(val kolonne: String, val cast: String = "") : Avgrensning {
        override fun tilSql(medTidsrom: Boolean) = "t.$kolonne in (select uuid$cast from perioder)"
    }

    /**
     * Tabellen har `aktor_id`. Uten tidsrom hentes alt for aktøren, med tidsrom kun rader der
     * [overlappMedPeriode] treffer en overlappende periode (null = holder at det finnes en).
     */
    data class Aktor(val overlappMedPeriode: String?) : Avgrensning {
        override fun tilSql(medTidsrom: Boolean): String {
            if (!medTidsrom) return "t.aktor_id = :aktorId"
            val periodebetingelse = overlappMedPeriode?.let { "where $it" }.orEmpty()
            return "t.aktor_id = :aktorId and exists (select 1 from perioder p $periodebetingelse)"
        }
    }

    companion object {
        private const val PERIODESLUTT = "coalesce(p.sluttdato, 'infinity'::timestamp)"

        fun tidspunktIPeriode(kolonne: String) = Aktor("t.$kolonne >= p.startdato and t.$kolonne <= $PERIODESLUTT")

        fun intervallOverlapperPeriode(start: String, slutt: String?) = Aktor(
            listOfNotNull(
                "t.$start <= $PERIODESLUTT",
                slutt?.let { "coalesce(t.$it, 'infinity'::timestamp) >= p.startdato" },
            ).joinToString(" and ")
        )
    }
}

enum class InnsynTabell(val avgrensning: Avgrensning) {
    AKTIVE_ARBEIDSSOKERPERIODER(Avgrensning.intervallOverlapperPeriode("startet_tidspunkt", null)),
    AO_KONTOR(Avgrensning.Oppfolgingsperiode("oppfolgingsperiode_id", "::uuid")),
    ESKALERINGSVARSEL(Avgrensning.intervallOverlapperPeriode("opprettet_dato", "avsluttet_dato")),
    HISTORIKK_FOR_REAKTIVERING(Avgrensning.Oppfolgingsperiode("oppfolgingsperiode")),
    KANDIDATER_FOR_UTMELDING(Avgrensning.Oppfolgingsperiode("oppfolgingsperiode_uuid")),
    KANDIDATER_FOR_UTMELDING_HENDELSER(Avgrensning.Oppfolgingsperiode("oppfolgingsperiode_uuid")),
    KANDIDATER_SOM_IKKE_KUNNE_AVSLUTTES(Avgrensning.Oppfolgingsperiode("oppfolgingsperiode_uuid")),
    KVP(Avgrensning.intervallOverlapperPeriode("opprettet_dato", "avsluttet_dato")),
    MAL(Avgrensning.tidspunktIPeriode("dato")),
    MANUELL_STATUS(Avgrensning.tidspunktIPeriode("opprettet_dato")),
    OPPFOLGINGSENHET_ENDRET(Avgrensning.tidspunktIPeriode("endret_dato")),
    OPPFOLGINGSPERIODE(Avgrensning.Oppfolgingsperiode("uuid")),
    OPPFOLGINGSTATUS(Avgrensning.Aktor(null)),
    SISTE_SYKMELDINGSTATUS(Avgrensning.Oppfolgingsperiode("oppfolgingsperiode_uuid", "::varchar")),
    VEILEDER_TILORDNINGER(Avgrensning.tidspunktIPeriode("sist_tilordnet"));

    val navn: String = name.lowercase()
}
