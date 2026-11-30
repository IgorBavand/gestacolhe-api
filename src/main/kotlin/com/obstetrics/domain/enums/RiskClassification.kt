package com.obstetrics.domain.enums

import com.fasterxml.jackson.annotation.JsonProperty

enum class RiskClassification(val wireName: String, val priority: Int, val description: String, val targetMinutes: Int) {
    @JsonProperty("VERMELHO")
    RED("VERMELHO", 1, "Atendimento imediato", 0),
    @JsonProperty("LARANJA")
    ORANGE("LARANJA", 2, "Muito urgente", 15),
    @JsonProperty("AMARELO")
    YELLOW("AMARELO", 3, "Urgente", 30),
    @JsonProperty("VERDE")
    GREEN("VERDE", 4, "Pouco urgente", 120),
    @JsonProperty("AZUL")
    BLUE("AZUL", 5, "Não urgente", 240)
}

enum class ClinicalState {
    @JsonProperty("PRESENTE") PRESENT,
    @JsonProperty("AUSENTE") ABSENT,
    @JsonProperty("DESCONHECIDO") UNKNOWN
}

enum class EncounterType {
    @JsonProperty("ADMINISTRATIVA") ADMINISTRATIVE,
    @JsonProperty("ROTINA_SEM_QUEIXA_AGUDA") ROUTINE_WITHOUT_ACUTE_COMPLAINT,
    @JsonProperty("QUEIXA_LEVE_ESTAVEL") MILD_STABLE_COMPLAINT,
    @JsonProperty("OUTRA") OTHER
}
