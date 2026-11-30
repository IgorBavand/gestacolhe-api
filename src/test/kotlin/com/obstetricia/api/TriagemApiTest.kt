package com.obstetricia.api

import org.junit.jupiter.api.Test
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["llm.openai-api-key="])
@AutoConfigureWebTestClient
@Import(TriagemApiTest.FixedClock::class)
class TriagemApiTest(@Autowired private val client: WebTestClient) {
    @Test
    fun `retorna IG DPP checklist e fallback com contrato JSON`() {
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
    fun `alerta estruturado retorna risco imediato`() {
        post("""{"queixaPrincipal":"Caso sintético","sinaisClinicos":{"PROLAPSO_CORDAO":"PRESENTE"}}""")
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.classificacaoRisco.cor").isEqualTo("VERMELHO")
            .jsonPath("$.classificacaoRisco.tempoAlvoMinutos").isEqualTo(0)
            .jsonPath("$.statusProcessamentoIa").isEqualTo("DISPENSADO_POR_PRIORIDADE")
    }

    @Test
    fun `texto sem confirmacao estruturada nao eleva hipertensao moderada a laranja`() {
        post("""{"queixaPrincipal":"Cefaleia intensa","paSistolica":150,"paDiastolica":95}""")
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.classificacaoRisco.cor").isEqualTo("AMARELO")
    }

    @Test
    fun `combina a hipertensao com a cefaleia documentada`() {
        post("""{"queixaPrincipal":"Cefaleia intensa","paSistolica":150,"paDiastolica":95,"sinaisClinicos":{"CEFALEIA_INTENSA":"PRESENTE"}}""")
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.classificacaoRisco.cor").isEqualTo("LARANJA")
            .jsonPath("$.statusProcessamentoIa").isEqualTo("DISPENSADO_POR_PRIORIDADE")
    }

    @Test
    fun `rejeita campo obrigatorio ausente e datas invalidas`() {
        post("{}").expectStatus().isBadRequest
        post("""{"queixaPrincipal":"Teste","dumIso":"2026-02-30"}""").expectStatus().isBadRequest
        post("""{"queixaPrincipal":"Teste","dumIso":"2026-12-01"}""").expectStatus().isBadRequest
    }

    @Test
    fun `rejeita dados inconsistentes e sinal desconhecido no contrato`() {
        post("""{"queixaPrincipal":"Teste","paSistolica":100,"paDiastolica":105}""")
            .expectStatus().isBadRequest.expectBody()
            .jsonPath("$.codigo").isEqualTo("DADOS_INCONSISTENTES")
        post("""{"queixaPrincipal":"Teste","sinaisClinicos":{"INEXISTENTE":"PRESENTE"}}""")
            .expectStatus().isBadRequest
    }

    @Test
    fun `rejeita corpo acima do limite`() {
        post("""{"queixaPrincipal":"${"a".repeat(17000)}"}""").expectStatus().isEqualTo(413)
    }

    @Test
    fun `processa atendimentos concorrentes com resultados independentes`() {
        val casos = listOf(139 to "INCONCLUSIVA", 140 to "AMARELO", 160 to "LARANJA")
        val execucoes = casos.map { (pa, resultado) ->
            CompletableFuture.runAsync {
                val resposta = post("""{"queixaPrincipal":"Teste","paSistolica":$pa,"paDiastolica":89}""")
                    .expectStatus().isOk.expectBody()
                if (resultado == "INCONCLUSIVA") {
                    resposta.jsonPath("$.classificacaoRisco.status").isEqualTo(resultado)
                } else {
                    resposta.jsonPath("$.classificacaoRisco.cor").isEqualTo(resultado)
                }
            }
        }
        CompletableFuture.allOf(*execucoes.toTypedArray()).join()
    }

    private fun post(json: String) = client.post().uri("/api/v1/obstetricia/triagem")
        .contentType(MediaType.APPLICATION_JSON)
        .bodyValue(json).exchange()

    @TestConfiguration(proxyBeanMethods = false)
    class FixedClock {
        @Bean
        @Primary
        fun referenceClock(): Clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC)
    }
}
