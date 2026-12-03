package com.obstetrics.telecare

import com.fasterxml.jackson.databind.JsonNode
import com.nimbusds.jose.JOSEObjectType
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.MACSigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.BodyInserters
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientException
import org.springframework.web.reactive.function.client.WebClientResponseException
import org.springframework.web.reactive.function.client.awaitBody
import org.springframework.web.reactive.function.client.awaitBodilessEntity
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.util.Date
import java.util.UUID

@ConfigurationProperties("twilio.video")
class TwilioVideoProperties(
    val accountSid: String = "",
    val apiKeySid: String = "",
    val apiKeySecret: String = ""
)

@Component
class TwilioVideo(private val properties: TwilioVideoProperties, private val clock: Clock, builder: WebClient.Builder) {
    private val logger = LoggerFactory.getLogger(TwilioVideo::class.java)
    private val client = builder.clone().baseUrl("https://video.twilio.com/v1").build()
    private val roomSid = Regex("RM[0-9a-fA-F]{32}")

    private fun requireConfiguration() {
        val invalidFields = buildList {
            if (!properties.accountSid.matches(Regex("AC[0-9a-fA-F]{32}"))) add("TWILIO_ACCOUNT_SID")
            if (!properties.apiKeySid.matches(Regex("SK[0-9a-fA-F]{32}"))) add("TWILIO_API_KEY_SID")
            if (properties.apiKeySecret.isBlank() || properties.apiKeySecret != properties.apiKeySecret.trim() ||
                properties.apiKeySecret.toByteArray().size < 32
            ) add("TWILIO_API_KEY_SECRET")
        }
        if (invalidFields.isNotEmpty()) {
            logger.warn("Twilio Video configuration missing or invalid: {}", invalidFields.joinToString())
            unavailable("Configuração do serviço de vídeo ausente ou inválida.")
        }
    }

    suspend fun createOrRecover(name: String): String = call("open room") {
        find(name)?.let { return@call it }
        try {
            client.post().uri("/Rooms")
                .headers { it.setBasicAuth(properties.apiKeySid, properties.apiKeySecret) }
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData("UniqueName", name)
                    .with("Type", "group").with("MaxParticipants", "2")
                    .with("RecordParticipantsOnConnect", "false")
                    .with("TranscribeParticipantsOnConnect", "false")
                    .with("EmptyRoomTimeout", "10").with("UnusedRoomTimeout", "10"))
                .retrieve().awaitBody<JsonNode>().let(::readRoomSid)
        } catch (error: WebClientResponseException) {
            if (error.statusCode.value() !in setOf(400, 409)) throw error
            find(name) ?: throw error
        }
    }

    private suspend fun find(name: String): String? = try {
        client.get().uri("/Rooms/{name}", name)
            .headers { it.setBasicAuth(properties.apiKeySid, properties.apiKeySecret) }
            .retrieve().awaitBody<JsonNode>().let(::readRoomSid)
    } catch (_: WebClientResponseException.NotFound) {
        null
    }

    suspend fun isRoomCompleted(sid: String): Boolean = call("check room status") {
        client.get().uri("/Rooms/{sid}", sid)
            .headers { it.setBasicAuth(properties.apiKeySid, properties.apiKeySecret) }
            .retrieve().awaitBody<JsonNode>().path("status").asText() == "completed"
    }

    suspend fun complete(sid: String) {
        call("close room") {
            val room = try {
                client.get().uri("/Rooms/{sid}", sid)
                    .headers { it.setBasicAuth(properties.apiKeySid, properties.apiKeySecret) }
                    .retrieve().awaitBody<JsonNode>()
            } catch (_: WebClientResponseException.NotFound) {
                return@call
            }
            if (room.path("status").asText() == "in-progress") {
                client.post().uri("/Rooms/{sid}", sid)
                    .headers { it.setBasicAuth(properties.apiKeySid, properties.apiKeySecret) }
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(BodyInserters.fromFormData("Status", "completed"))
                    .retrieve().awaitBodilessEntity()
            }
        }
    }

    internal suspend fun patientRoomAccess(sid: String, physician: String, patient: String): PatientRoomAccess =
        call("check room participants") {
            val connected = participants(sid, "connected")
            if (connected.any { it.path("identity").asText() == physician && it.path("status").asText() == "connected" }) {
                return@call PatientRoomAccess(physicianPresent = true)
            }
            val previouslyJoined = connected.any { it.path("identity").asText() == patient } ||
                participants(sid, "disconnected", patient).any {
                    it.path("identity").asText() == patient && it.path("status").asText() == "disconnected"
                }
            PatientRoomAccess(patientPreviouslyJoined = previouslyJoined)
        }

    private suspend fun participants(sid: String, status: String, identity: String? = null) = client.get()
        .uri { builder ->
            builder.path("/Rooms/{sid}/Participants").queryParam("Status", status)
            if (identity != null) builder.queryParam("Identity", identity)
            builder.build(sid)
        }.headers { it.setBasicAuth(properties.apiKeySid, properties.apiKeySecret) }
        .retrieve().awaitBody<JsonNode>().path("participants")

    fun access(sid: String, identity: String): VideoAccess {
        requireConfiguration()
        val issued = clock.instant()
        val expires = issued.plusSeconds(300)
        val jwt = SignedJWT(
            JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).contentType("twilio-fpa;v=1").build(),
            JWTClaimsSet.Builder().issuer(properties.apiKeySid).subject(properties.accountSid)
                .jwtID("${properties.apiKeySid}-${UUID.randomUUID()}")
                .issueTime(Date.from(issued)).expirationTime(Date.from(expires))
                .claim("grants", mapOf("identity" to identity, "video" to mapOf("room" to sid))).build()
        )
        jwt.sign(MACSigner(properties.apiKeySecret.toByteArray()))
        return VideoAccess(jwt.serialize(), sid, expires)
    }

    private fun readRoomSid(response: JsonNode): String {
        val sid = response.path("sid").asText()
        if (!roomSid.matches(sid)) {
            logger.warn("Twilio Video returned a response without a valid Room SID.")
            unavailable("Resposta inválida do serviço de vídeo.")
        }
        return sid
    }

    private suspend fun <T : Any> call(name: String, operation: suspend () -> T): T {
        requireConfiguration()
        return try {
            withTimeoutOrNull(8_000) { operation() } ?: run {
                logger.warn("Twilio Video timed out while attempting to {}.", name)
                unavailable("O serviço de vídeo demorou para responder.")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: WebClientResponseException) {
            val code = runCatching { error.getResponseBodyAs(JsonNode::class.java)?.path("code") }
                .getOrNull()?.takeIf { it.isIntegralNumber && it.canConvertToInt() }?.intValue()
            logger.warn("Twilio Video failed to {}: upstream HTTP {}, provider code {}.", name, error.statusCode.value(), code)
            unavailable("O provedor de vídeo rejeitou a operação.")
        } catch (error: WebClientException) {
            logger.warn("Twilio Video could not {}: {}.", name, error.javaClass.simpleName)
            unavailable("Falha de comunicação com o serviço de vídeo.")
        }
    }

    private fun unavailable(message: String): Nothing =
        throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, message)
}
