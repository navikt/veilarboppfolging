package no.nav.veilarboppfolging.eventsLogger

import com.google.cloud.bigquery.BigQuery
import com.google.cloud.bigquery.BigQueryError
import com.google.cloud.bigquery.BigQueryException
import com.google.cloud.bigquery.InsertAllRequest
import com.google.cloud.bigquery.InsertAllResponse
import no.nav.common.job.leader_election.LeaderElectionClient
import no.nav.veilarboppfolging.LocalDatabaseSingleton
import no.nav.veilarboppfolging.test.DbTestUtils
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate

class BigQueryOutboxCronTest {
    private val outboxRepository =
        BigQueryOutboxRepository(NamedParameterJdbcTemplate(LocalDatabaseSingleton.jdbcTemplate))
    private val bigQuery: BigQuery = mock()
    private val leaderElectionClient: LeaderElectionClient = mock { on { isLeader } doReturn true }
    private val bigQueryOutboxCron = BigQueryOutboxCron(leaderElectionClient, outboxRepository, bigQuery)
    private val bigQueryClient = BigQueryClientImplementation(outboxRepository)

    @BeforeEach
    fun setUp() {
        DbTestUtils.cleanupTestDb()
    }

    @Test
    fun `vellykket sending - rader sendes med insertId og slettes fra outbox`() {
        outboxRepository.lagre("TABELL", mapOf("id" to "1", "flagg" to true, "antall" to 3))
        val ok = bigQueryResponse(emptyMap())
        whenever(bigQuery.insertAll(any())).thenReturn(ok)

        bigQueryOutboxCron.sendUsendteRader()

        val captor = argumentCaptor<InsertAllRequest>()
        verify(bigQuery).insertAll(captor.capture())
        val request = captor.firstValue
        assertThat(request.table.dataset).isEqualTo(BigQueryClientImplementation.DATASET_NAME)
        assertThat(request.table.table).isEqualTo("TABELL")
        val rad = request.rows.single()
        assertThat(rad.id).startsWith("outbox-")
        assertThat(rad.content).containsEntry("id", "1").containsEntry("flagg", true).containsEntry("antall", 3)
        assertThat(outboxRepository.hentUsendte(10)).isEmpty()
    }

    @Test
    fun `BigQueryClient legger rader i outbox`() {
        bigQueryClient.loggUnder18()

        val rad = outboxRepository.hentUsendte(10).single()
        assertThat(rad.tableName).isEqualTo("UNDER18_EVENTS")
        assertThat(rad.row).containsKey("timestamp")
        verifyNoInteractions(bigQuery)
    }

    @Test
    fun `exception fra BigQuery - rader blir liggende og antall forsok okes`() {
        outboxRepository.lagre("TABELL", mapOf("id" to "1"))
        whenever(bigQuery.insertAll(any())).doThrow(BigQueryException(503, "nede"))

        bigQueryOutboxCron.sendUsendteRader()

        val rad = outboxRepository.hentUsendte(10).single()
        assertThat(rad.attempts).isEqualTo(1)
    }

    @Test
    fun `første insert ok, andre insert feiler - kun rad nr 2 blir liggende`() {
        outboxRepository.lagre("TABELL", mapOf("id" to "1"))
        outboxRepository.lagre("TABELL", mapOf("id" to "2"))
        val delvisFeil = bigQueryResponse(mapOf(1L to listOf(BigQueryError("invalid", "felt", "ugyldig verdi"))))
        whenever(bigQuery.insertAll(any())).thenReturn(delvisFeil)

        bigQueryOutboxCron.sendUsendteRader()

        val gjenstaende = outboxRepository.hentUsendte(10).single()
        assertThat(gjenstaende.row).containsEntry("id", "2")
        assertThat(gjenstaende.attempts).isEqualTo(1)
    }

    @Test
    fun `ikke leder - sender ingenting`() {
        outboxRepository.lagre("TABELL", mapOf("id" to "1"))
        whenever(leaderElectionClient.isLeader).thenReturn(false)

        bigQueryOutboxCron.prosesserOutbox()

        verifyNoInteractions(bigQuery)
    }

    private fun bigQueryResponse(errors: Map<Long, List<BigQueryError>>): InsertAllResponse =
        mock { on { insertErrors } doReturn errors }
}
