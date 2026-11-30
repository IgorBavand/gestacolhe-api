package com.obstetricia.api.exception

import org.springframework.core.io.buffer.DataBufferLimitException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.bind.support.WebExchangeBindException
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.ServerWebInputException

data class ErroApi(val codigo: String, val mensagem: String, val requestId: String, val campos: List<String> = emptyList())

@RestControllerAdvice
class GlobalExceptionHandler {
    @ExceptionHandler(WebExchangeBindException::class)
    fun campos(ex: WebExchangeBindException, exchange: ServerWebExchange) = erro(
        HttpStatus.BAD_REQUEST, "VALIDACAO", "Revise os campos informados.", exchange,
        ex.fieldErrors.map { it.field }.distinct().sorted()
    )

    @ExceptionHandler(ServerWebInputException::class, DataBufferLimitException::class)
    fun entrada(ex: Exception, exchange: ServerWebExchange): ResponseEntity<ErroApi> {
        if (generateSequence<Throwable>(ex) { it.cause }.any { it is DataBufferLimitException }) {
            return erro(HttpStatus.PAYLOAD_TOO_LARGE, "CORPO_MUITO_GRANDE", "Limite de 16 KiB por requisição.", exchange)
        }
        return erro(HttpStatus.BAD_REQUEST, "JSON_INVALIDO", "Corpo ausente ou JSON incompatível com o contrato.", exchange)
    }

    @ExceptionHandler(IllegalArgumentException::class)
    fun inconsistencia(ex: IllegalArgumentException, exchange: ServerWebExchange) =
        erro(HttpStatus.BAD_REQUEST, "DADOS_INCONSISTENTES", "Revise datas, sintomas e medidas clínicas.", exchange)

    @ExceptionHandler(ResponseStatusException::class)
    fun status(ex: ResponseStatusException, exchange: ServerWebExchange) =
        response(ex.statusCode.value(), "REQUISICAO_REJEITADA", "Revise a requisição HTTP.", exchange)

    @ExceptionHandler(Exception::class)
    fun inesperado(exchange: ServerWebExchange) =
        erro(HttpStatus.INTERNAL_SERVER_ERROR, "ERRO_INTERNO", "Falha ao processar a triagem.", exchange)

    private fun erro(status: HttpStatus, codigo: String, mensagem: String, exchange: ServerWebExchange, campos: List<String> = emptyList()) =
        response(status.value(), codigo, mensagem, exchange, campos)

    private fun response(status: Int, codigo: String, mensagem: String, exchange: ServerWebExchange, campos: List<String> = emptyList()) =
        ResponseEntity.status(status).body(ErroApi(codigo, mensagem, exchange.request.id, campos))
}
