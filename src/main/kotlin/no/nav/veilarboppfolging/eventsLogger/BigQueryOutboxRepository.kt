package no.nav.veilarboppfolging.eventsLogger

import no.nav.common.json.JsonUtils
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository

@Repository
class BigQueryOutboxRepository(
    private val db: NamedParameterJdbcTemplate,
) {
    fun lagre(tableName: String, row: Map<String, Any?>) {
        db.update(
            "INSERT INTO bigquery_outbox (table_name, row_json) VALUES (:tableName, :row::jsonb)",
            mapOf(
                "tableName" to tableName,
                "row" to JsonUtils.getMapper().writeValueAsString(row),
            )
        )
    }

    fun hentUsendte(limit: Int): List<BigQueryOutboxRad> {
        val sql = """
            SELECT id, table_name, row_json, attempts FROM bigquery_outbox
            ORDER BY id
            LIMIT :limit
        """.trimIndent()
        return db.query(sql, mapOf("limit" to limit)) { rs, _ ->
            BigQueryOutboxRad(
                id = rs.getLong("id"),
                tableName = rs.getString("table_name"),
                row = JsonUtils.getMapper().readValue(rs.getString("row_json"), Map::class.java)
                    .entries.associate { (key, value) -> key.toString() to value },
                attempts = rs.getInt("attempts"),
            )
        }
    }

    fun slett(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        db.update("DELETE FROM bigquery_outbox WHERE id IN (:ids)", mapOf("ids" to ids))
    }

    fun markerFeilet(id: Long, feilmelding: String?) {
        db.update(
            "UPDATE bigquery_outbox SET attempts = attempts + 1, last_error = :feilmelding, updated_at = current_timestamp WHERE id = :id",
            mapOf("id" to id, "feilmelding" to feilmelding)
        )
    }
}
