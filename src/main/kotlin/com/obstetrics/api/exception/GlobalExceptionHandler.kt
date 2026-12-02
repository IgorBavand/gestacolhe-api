package com.obstetrics.api.exception

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetrics.api.dto.TriageRequest
import org.springframework.core.io.buffer.DataBufferLimitException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.bind.support.WebExchangeBindException
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.ServerWebInputException

data class ApiError(
    @get:JsonProperty("codigo")
    @param:JsonProperty("codigo")
    val code: String,
    @get:JsonProperty("mensagem")
    @param:JsonProperty("mensagem")
    val message: String,
    val requestId: String,
    @get:JsonProperty("campos")
    @param:JsonProperty("campos")
    val fields: List<String> = emptyList()
)

@RestControllerAdvice
class GlobalExceptionHandler(mapper: ObjectMapper) {
    private val requestFieldNames = mapper.deserializationConfig
        .introspect(mapper.constructType(TriageRequest::class.java))
        .findProperties()
        .associate { it.internalName to it.name }

    @ExceptionHandler(WebExchangeBindException::class)
    fun fields(ex: WebExchangeBindException, exchange: ServerWebExchange) = errorResponse(
        HttpStatus.BAD_REQUEST, "VALIDACAO", "Revise os campos informados.", exchange,
        ex.fieldErrors.map { requestFieldNames[it.field] ?: it.field }.distinct().sorted()
    )

    @ExceptionHandler(ServerWebInputException::class, DataBufferLimitException::class)
    fun invalidInput(ex: Exception, exchange: ServerWebExchange): ResponseEntity<ApiError> {
        if (generateSequence<Throwable>(ex) { it.cause }.any { it is DataBufferLimitException }) {
            return errorResponse(HttpStatus.PAYLOAD_TOO_LARGE, "CORPO_MUITO_GRANDE", "Limite de 16 KiB por requisição.", exchange)
        }
        return errorResponse(HttpStatus.BAD_REQUEST, "JSON_INVALIDO", "Corpo ausente ou JSON incompatível com o contrato.", exchange)
    }

    @ExceptionHandler(IllegalArgumentException::class)
    fun inconsistentData(ex: IllegalArgumentException, exchange: ServerWebExchange) =
        errorResponse(HttpStatus.BAD_REQUEST, "DADOS_INCONSISTENTES", "Revise datas, sintomas e medidas clínicas.", exchange)

    @ExceptionHandler(ResponseStatusException::class)
    fun status(ex: ResponseStatusException, exchange: ServerWebExchange): ResponseEntity<ApiError> {
        if (ex.statusCode == HttpStatus.SERVICE_UNAVAILABLE) {
            return response(ex.statusCode.value(), "SERVICO_INDISPONIVEL",
                "O serviço está indisponível no momento. Tente novamente.", exchange)
        }
        return response(ex.statusCode.value(), "REQUISICAO_REJEITADA", "Revise a requisição HTTP.", exchange)
    }

    @ExceptionHandler(Exception::class)
    fun unexpectedError(exchange: ServerWebExchange) =
        errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "ERRO_INTERNO", "Falha ao processar a triagem.", exchange)

    private fun errorResponse(status: HttpStatus, code: String, message: String, exchange: ServerWebExchange, fields: List<String> = emptyList()) =
        response(status.value(), code, message, exchange, fields)

    private fun response(status: Int, code: String, message: String, exchange: ServerWebExchange, fields: List<String> = emptyList()) =
        ResponseEntity.status(status).body(ApiError(code, message, exchange.request.id, fields))
}
