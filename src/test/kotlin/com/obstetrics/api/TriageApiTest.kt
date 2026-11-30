package com.obstetrics.api

import com.obstetrics.records.StaffDirectory
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.support.TransactionTemplate
import reactor.core.publisher.Mono
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CompletableFuture

@SpringBootTest(properties = [
    "llm.openai-api-key=",
    "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration"
])
@AutoConfigureWebTestClient
@Import(TriageApiTest.FixedClock::class)
class TriageApiTest(@param:Autowired private val client: WebTestClient) {
    @MockitoBean private lateinit var staff: StaffDirectory
    @MockitoBean private lateinit var jdbc: JdbcClient
    @MockitoBean private lateinit var transactions: TransactionTemplate

    @Test
    fun `rejects requests without a bearer token`() {
        client.post().uri("/api/v1/obstetricia/triagem").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""{"queixaPrincipal":"Caso sintético"}""").exchange().expectStatus().isUnauthorized
    }
    @Test
    fun `returns dating checklist and fallback in the JSON contract`() {
        post("""{"queixaPrincipal":"Queixa sintética","dumIso":"2026-05-10","paSistolica":140,"paDiastolica":90}""")
            .expectStatus().isOk
            .expectHeader().exists("X-Request-Id")
            .expectHeader().valueEquals("Cache-Control", "no-store")
            .expectBody()
            .jsonPath("$.idadeGestacional.semanas").isEqualTo(29)
            .jsonPath("$.idadeGestacional.dias").isEqualTo(1)
            .jsonPath("$.dppIso").isEqualTo("2027-02-14")
            .jsonPath("$.classificacaoRisco.cor").isEqualTo("AMARELO")
            .jsonPath("$.checklistPreNatal[?(@.item.id == 'vsr')]").isNotEmpty()
            .jsonPath("$.statusProcessamentoIa").isEqualTo("INDISPONIVEL")
            .jsonPath("$.evolucaoSbar.avaliacao").isNotEmpty()
            .jsonPath("$.avisoClinico").isNotEmpty()
    }

    @Test
    fun `returns immediate risk for a structured warning`() {
        post("""{"queixaPrincipal":"Caso sintético","sinaisClinicos":{"PROLAPSO_CORDAO":"PRESENTE"}}""")
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.classificacaoRisco.cor").isEqualTo("VERMELHO")
            .jsonPath("$.classificacaoRisco.tempoAlvoMinutos").isEqualTo(0)
            .jsonPath("$.statusProcessamentoIa").isEqualTo("DISPENSADO_POR_PRIORIDADE")
    }

    @Test
    fun `does not escalate moderate blood pressure based on free text`() {
        post("""{"queixaPrincipal":"Cefaleia intensa","paSistolica":150,"paDiastolica":95}""")
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.classificacaoRisco.cor").isEqualTo("AMARELO")
    }

    @Test
    fun `escalates moderate blood pressure with documented headache`() {
        post("""{"queixaPrincipal":"Cefaleia intensa","paSistolica":150,"paDiastolica":95,"sinaisClinicos":{"CEFALEIA_INTENSA":"PRESENTE"}}""")
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.classificacaoRisco.cor").isEqualTo("LARANJA")
            .jsonPath("$.statusProcessamentoIa").isEqualTo("DISPENSADO_POR_PRIORIDADE")
    }

    @Test
    fun `rejects missing complaint and invalid dates`() {
        post("{}").expectStatus().isBadRequest
        post("""{"queixaPrincipal":" "}""").expectStatus().isBadRequest.expectBody()
            .jsonPath("$.campos[0]").isEqualTo("queixaPrincipal")
        post("""{"queixaPrincipal":"Teste","dumIso":"2026-02-30"}""").expectStatus().isBadRequest
        post("""{"queixaPrincipal":"Teste","dumIso":"2026-12-01"}""").expectStatus().isBadRequest
    }

    @Test
    fun `rejects inconsistent data and unrecognized signs`() {
        post("""{"queixaPrincipal":"Teste","paSistolica":100,"paDiastolica":105}""")
            .expectStatus().isBadRequest.expectBody()
            .jsonPath("$.codigo").isEqualTo("DADOS_INCONSISTENTES")
        post("""{"queixaPrincipal":"Teste","sinaisClinicos":{"INEXISTENTE":"PRESENTE"}}""")
            .expectStatus().isBadRequest
    }

    @Test
    fun `rejects an oversized request body`() {
        post("""{"queixaPrincipal":"${"a".repeat(17000)}"}""").expectStatus().isEqualTo(413)
    }

    @Test
    fun `keeps concurrent encounters independent`() {
        val cases = listOf(139 to "INCONCLUSIVA", 140 to "AMARELO", 160 to "LARANJA")
        val requests = cases.map { (bloodPressure, result) ->
            CompletableFuture.runAsync {
                val response = post("""{"queixaPrincipal":"Teste","paSistolica":$bloodPressure,"paDiastolica":89}""")
                    .expectStatus().isOk.expectBody()
                if (result == "INCONCLUSIVA") {
                    response.jsonPath("$.classificacaoRisco.status").isEqualTo(result)
                } else {
                    response.jsonPath("$.classificacaoRisco.cor").isEqualTo(result)
                }
            }
        }
        CompletableFuture.allOf(*requests.toTypedArray()).join()
    }

    private fun post(json: String) = client.post().uri("/api/v1/obstetricia/triagem")
        .headers { it.setBearerAuth("test-token") }
        .contentType(MediaType.APPLICATION_JSON)
        .bodyValue(json).exchange()

    @TestConfiguration(proxyBeanMethods = false)
    class FixedClock {
        @Bean
        fun testJwtDecoder(): ReactiveJwtDecoder = ReactiveJwtDecoder { token ->
            Mono.just(Jwt.withTokenValue(token).header("alg", "RS256").subject("test-clinician").build())
        }

        @Bean
        @Primary
        fun referenceClock(): Clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC)
    }
}
