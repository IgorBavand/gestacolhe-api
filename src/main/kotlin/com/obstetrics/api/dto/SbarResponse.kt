package com.obstetrics.api.dto

import com.fasterxml.jackson.annotation.JsonProperty
data class SbarResponse(
    @get:JsonProperty("situacao")
    @param:JsonProperty("situacao")
    val situation: String,
    @get:JsonProperty("breveHistorico")
    @param:JsonProperty("breveHistorico")
    val background: String,
    @get:JsonProperty("avaliacao")
    @param:JsonProperty("avaliacao")
    val assessment: String,
    @get:JsonProperty("recomendacao")
    @param:JsonProperty("recomendacao")
    val recommendation: String
)
