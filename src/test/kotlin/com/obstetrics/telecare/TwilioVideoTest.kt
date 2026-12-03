package com.obstetrics.telecare

import com.nimbusds.jose.crypto.MACVerifier
import com.nimbusds.jwt.SignedJWT
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.server.ResponseStatusException
import reactor.core.publisher.Mono
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class TwilioVideoTest {
    private val now = Instant.parse("2026-11-30T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val secret = "synthetic-secret-for-token-test-012345"
    private val account = "AC" + "1".repeat(32)
    private val key = "SK" + "2".repeat(32)
    private val sid = "RM" + "3".repeat(32)
    private val properties = TwilioVideoProperties(account, key, secret)

    @Test
    fun `signs a short-lived token for exactly one room and a technical identity`() {
        val video = TwilioVideo(properties, clock, WebClient.builder())
        val access = video.access(sid, "patient-test")
        val token = SignedJWT.parse(access.token)
        assertTrue(token.verify(MACVerifier(secret.toByteArray())))
        assertEquals("twilio-fpa;v=1", token.header.contentType)
        assertEquals(key, token.jwtClaimsSet.issuer)
        assertEquals(account, token.jwtClaimsSet.subject)
        assertEquals(now.plusSeconds(300), token.jwtClaimsSet.expirationTime.toInstant())
        assertEquals(mapOf("identity" to "patient-test", "video" to mapOf("room" to sid)),
            token.jwtClaimsSet.getJSONObjectClaim("grants"))
    }

    @Test
    fun `creates by unique name and recovers an existing room without a second POST`() = runBlocking {
        val methods = mutableListOf<HttpMethod>()
        var exists = false
        val builder = WebClient.builder().exchangeFunction { request ->
            methods += request.method()
            assertEquals("video.twilio.com", request.url().host)
            assertTrue(request.headers().getFirst("Authorization")!!.startsWith("Basic "))
            if (request.method() == HttpMethod.GET) {
                assertEquals("/v1/Rooms/gestacolhe-test", request.url().path)
            } else {
                assertEquals("/v1/Rooms", request.url().path)
                exists = true
            }
            Mono.just(if (exists) {
                ClientResponse.create(HttpStatus.OK).header("Content-Type", "application/json")
                    .body("""{"sid":"$sid"}""").build()
            } else ClientResponse.create(HttpStatus.NOT_FOUND).build())
        }
        val video = TwilioVideo(properties, clock, builder)
        assertEquals(sid, video.createOrRecover("gestacolhe-test"))
        assertEquals(sid, video.createOrRecover("gestacolhe-test"))
        assertEquals(listOf(HttpMethod.GET, HttpMethod.POST, HttpMethod.GET), methods)
    }

    @Test
    fun `a patient who already joined can return while the physician is absent`() = runBlocking {
        var physicianPresent = false
        var patientPreviouslyJoined = false
        val builder = WebClient.builder().exchangeFunction { request ->
            assertEquals("/v1/Rooms/$sid/Participants", request.url().path)
            val participants = when (request.url().query) {
                "Status=connected" -> if (physicianPresent)
                    """[{"identity":"physician-test","status":"connected"}]""" else "[]"
                "Status=disconnected&Identity=patient-test" -> if (patientPreviouslyJoined)
                    """[{"identity":"patient-test","status":"disconnected"}]"""
                    else """[{"identity":"other-patient","status":"disconnected"}]"""
                else -> error("Unexpected participant filter")
            }
            Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", "application/json")
                .body("""{"participants":$participants}""").build())
        }
        val video = TwilioVideo(properties, clock, builder)
        assertEquals(PatientRoomAccess(), video.patientRoomAccess(sid, "physician-test", "patient-test"))
        physicianPresent = true
        assertEquals(PatientRoomAccess(physicianPresent = true), video.patientRoomAccess(sid, "physician-test", "patient-test"))
        physicianPresent = false
        patientPreviouslyJoined = true
        assertEquals(PatientRoomAccess(patientPreviouslyJoined = true), video.patientRoomAccess(sid, "physician-test", "patient-test"))
    }

    @Test
    fun `recognizes completed rooms without treating a live room as closed`() = runBlocking {
        var status = "in-progress"
        val builder = WebClient.builder().exchangeFunction { request ->
            assertEquals("/v1/Rooms/$sid", request.url().path)
            Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", "application/json")
                .body("""{"status":"$status"}""").build())
        }
        val video = TwilioVideo(properties, clock, builder)
        assertFalse(video.isRoomCompleted(sid))
        status = "completed"
        assertTrue(video.isRoomCompleted(sid))
    }

    @Test
    fun `rejects video access when credentials are missing`() {
        val video = TwilioVideo(TwilioVideoProperties(), clock, WebClient.builder())
        val error = assertThrows(ResponseStatusException::class.java) { video.access(sid, "patient-test") }
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.statusCode)
        assertEquals("Configuração do serviço de vídeo ausente ou inválida.", error.reason)
    }

    @Test
    fun `maps a Twilio authentication failure to a sanitized service unavailable response`() {
        val builder = WebClient.builder().exchangeFunction {
            Mono.just(ClientResponse.create(HttpStatus.UNAUTHORIZED)
                .header("Content-Type", "application/json")
                .body("""{"code":20003,"message":"synthetic provider detail"}""").build())
        }
        val video = TwilioVideo(properties, clock, builder)
        val error = assertThrows(ResponseStatusException::class.java) {
            runBlocking { video.createOrRecover("gestacolhe-test") }
        }
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.statusCode)
        assertEquals("O provedor de vídeo rejeitou a operação.", error.reason)
    }
}
