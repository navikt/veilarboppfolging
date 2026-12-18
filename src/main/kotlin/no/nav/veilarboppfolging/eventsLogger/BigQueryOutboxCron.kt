package no.nav.veilarboppfolging.eventsLogger

import com.google.cloud.bigquery.BigQuery
import com.google.cloud.bigquery.InsertAllRequest
import com.google.cloud.bigquery.TableId
import no.nav.common.job.JobRunner
import no.nav.common.job.leader_election.LeaderElectionClient
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled

class BigQueryOutboxCron(
    private val leaderElectionClient: LeaderElectionClient,
    private val outboxRepository: BigQueryOutboxRepository,
    private val bigQuery: BigQuery,
) {
    companion object {
        const val BATCH_SIZE = 500
    }

    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 30_000, initialDelay = 60_000)
    fun prosesserOutbox() {
        if (!leaderElectionClient.isLeader) {
            return
        }
        JobRunner.run("bigquery_outbox") { sendUsendteRader() }
    }

    fun sendUsendteRader() {
        outboxRepository.hentUsendte(limit = BATCH_SIZE)
            .groupBy { it.tableName }
            .forEach { (tableName, rader) -> sendRader(tableName, rader) }
    }

    private fun sendRader(tableName: String, rader: List<BigQueryOutboxRad>) {
        val request = InsertAllRequest.newBuilder(TableId.of(BigQueryClientImplementation.DATASET_NAME, tableName))
            .apply { rader.forEach { addRow("outbox-${it.id}", it.row) } }
            .build()

        val insertErrors = runCatching { bigQuery.insertAll(request).insertErrors }
            .getOrElse { e ->
                log.error("Kunne ikke sende ${rader.size} rader til BigQuery-tabell $tableName", e)
                rader.forEach { markerFeilet(it, e.message) }
                return
            }

        val (feilet, ok) = rader.withIndex().partition { insertErrors.containsKey(it.index.toLong()) }
        log.info("Har sendt ${rader.size} rader for tabell $tableName til BigQuery. Ok: ${ok.size}, feilet: ${feilet.size}.")
        outboxRepository.slett(ok.map { it.value.id })
        feilet.forEach { (index, rad) ->
            val feilmelding = insertErrors[index.toLong()].toString()
            log.error("Feil ved innsetting av outbox-rad ${rad.id} i BigQuery-tabell $tableName: $feilmelding")
            markerFeilet(rad, feilmelding)
        }
    }

    private fun markerFeilet(rad: BigQueryOutboxRad, feilmelding: String?) {
        outboxRepository.markerFeilet(rad.id, feilmelding)
    }
}
