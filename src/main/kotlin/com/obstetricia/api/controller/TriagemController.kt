package com.obstetricia.api.controller

import com.obstetricia.api.dto.TriagemRequest
import com.obstetricia.api.dto.TriagemResponse
import com.obstetricia.application.TriagemService
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
class TriagemController(private val triagem: TriagemService) {
    @Operation(summary = "Calcula triagem obstétrica candidata e produz um rascunho SBAR.")
    @PostMapping(
        "/api/v1/obstetricia/triagem",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    suspend fun triar(@Valid @RequestBody request: TriagemRequest): TriagemResponse = triagem.triar(request)
}
