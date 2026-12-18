package no.nav.veilarboppfolging.eventsLogger

data class BigQueryOutboxRad(
    val id: Long,
    val tableName: String,
    val row: Map<String, Any?>,
    val attempts: Int,
)
