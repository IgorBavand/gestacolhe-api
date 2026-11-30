package com.obstetrics.domain.model

import com.fasterxml.jackson.annotation.JsonProperty
import com.obstetrics.domain.enums.ClinicalState
import com.obstetrics.domain.enums.EncounterType

enum class ClinicalSign(val wireName: String, val description: String) {
    @JsonProperty("CONVULSAO_OU_ECLAMPSIA")
    SEIZURE_OR_ECLAMPSIA("CONVULSAO_OU_ECLAMPSIA", "Convulsão ou eclâmpsia"),
    @JsonProperty("INSTABILIDADE_HEMODINAMICA")
    HEMODYNAMIC_INSTABILITY("INSTABILIDADE_HEMODINAMICA", "Instabilidade hemodinâmica"),
    @JsonProperty("HEMORRAGIA_GRAVE")
    SEVERE_HEMORRHAGE("HEMORRAGIA_GRAVE", "Hemorragia grave"),
    @JsonProperty("PROLAPSO_CORDAO")
    CORD_PROLAPSE("PROLAPSO_CORDAO", "Prolapso de cordão"),
    @JsonProperty("BRADICARDIA_FETAL_GRAVE")
    SEVERE_FETAL_BRADYCARDIA("BRADICARDIA_FETAL_GRAVE", "Bradicardia fetal grave"),
    @JsonProperty("IMINENCIA_ECLAMPSIA")
    IMPENDING_ECLAMPSIA("IMINENCIA_ECLAMPSIA", "Sinais de iminência de eclâmpsia"),
    @JsonProperty("CEFALEIA_INTENSA")
    SEVERE_HEADACHE("CEFALEIA_INTENSA", "Cefaleia intensa"),
    @JsonProperty("ALTERACOES_VISUAIS")
    VISUAL_DISTURBANCE("ALTERACOES_VISUAIS", "Alterações visuais ou escotomas"),
    @JsonProperty("DOR_EPIGASTRICA")
    EPIGASTRIC_PAIN("DOR_EPIGASTRICA", "Dor epigástrica"),
    @JsonProperty("SANGRAMENTO_MODERADO_OU_INTENSO")
    MODERATE_OR_HEAVY_BLEEDING("SANGRAMENTO_MODERADO_OU_INTENSO", "Sangramento moderado ou intenso"),
    @JsonProperty("REDUCAO_MOVIMENTOS_FETAIS_RELEVANTE")
    CLINICALLY_RELEVANT_REDUCED_FETAL_MOVEMENT("REDUCAO_MOVIMENTOS_FETAIS_RELEVANTE", "Redução ou ausência de movimentos fetais relevante para a IG e o contexto"),
    @JsonProperty("SUSPEITA_PERDA_LIQUIDO")
    SUSPECTED_AMNIOTIC_FLUID_LEAK("SUSPEITA_PERDA_LIQUIDO", "Suspeita de perda de líquido amniótico"),
    @JsonProperty("TRABALHO_PARTO_ATIVO")
    ACTIVE_LABOR("TRABALHO_PARTO_ATIVO", "Trabalho de parto ativo"),
    @JsonProperty("FEBRE_RELEVANTE")
    CLINICALLY_RELEVANT_FEVER("FEBRE_RELEVANTE", "Febre avaliada no contexto clínico")
}

data class ClinicalData(
    val systolicBloodPressure: Int?,
    val diastolicBloodPressure: Int?,
    val heartRate: Int?,
    val temperature: Double?,
    val signs: Map<ClinicalSign, ClinicalState>,
    val encounterType: EncounterType?
)
