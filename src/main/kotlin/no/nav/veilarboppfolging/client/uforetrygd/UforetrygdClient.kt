package no.nav.veilarboppfolging.client.uforetrygd

import java.time.LocalDate
import java.util.function.Supplier
import no.nav.common.types.identer.Fnr
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import tools.jackson.module.kotlin.readValue

class UforetrygdClient(
    private val baseUrl: String,
    private val tokenProvider: Supplier<String>,
    private val httpClient: OkHttpClient,
) {
    private val objectMapper: JsonMapper = JsonMapper.builder()
        .addModule(KotlinModule.Builder().build())
        .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build()

    private val mediaTypeJson = "application/json".toMediaType()

    fun erDeltakerIUngdomsprogrammet(personident: Fnr): Boolean {
        val request = Request.Builder()
            .url("$baseUrl/api/uforetrygd/ekstern/modia/vedtak")
            .addHeader("Authorization", "Bearer ${tokenProvider.get()}")
            .post(
                objectMapper.writeValueAsString(UforetrygdRequest(personident.get()))
                    .toRequestBody(mediaTypeJson)
            )
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw RuntimeException("Klarte ikke å sjekke uføretrygd, status=${response.code}")
            }

            val body = response.body?.string()
                ?: throw RuntimeException("Body mangler i respons fra uføretrygd-api")

            val uforetrygdResponse = objectMapper.readValue<UforetrygdResponse>(body)
            return uforetrygdResponse.harUforetrygd()
        }
    }
}

data class UforetrygdRequest(
    val fnr: String
)

data class UforetrygdResponse(
    val lopendeUforetrygd: Boolean,
    val uforegrad: Int?,
    val forsteVirkningstidspunkt: LocalDate?,
) {
    fun harUforetrygd(): Boolean {
        return !(!lopendeUforetrygd || uforegrad == null || forsteVirkningstidspunkt == null) && uforegrad == 100
    }
}
