package com.obstetrics.api.controller

import com.obstetrics.api.dto.TriageRequest
import com.obstetrics.api.dto.TriageResponse
import com.obstetrics.application.TriageService
import com.obstetrics.records.StaffDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import io.swagger.v3.oas.annotations.Operation
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
class TriageController(private val triageService: TriageService, private val staff: StaffDirectory) {
    @Operation(summary = "Calcula triagem obstétrica candidata e produz um rascunho SBAR.")
    @PostMapping(
        "/api/v1/obstetricia/triagem",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    suspend fun triage(@Valid @RequestBody request: TriageRequest, @AuthenticationPrincipal jwt: Jwt): TriageResponse {
        withContext(Dispatchers.IO) { staff.requireClinician(jwt.subject) }
        return triageService.triage(request)
    }
}
