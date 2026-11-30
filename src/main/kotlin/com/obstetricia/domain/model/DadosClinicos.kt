package com.obstetricia.domain.model

import com.obstetricia.domain.enums.EstadoClinico
import com.obstetricia.domain.enums.TipoDemanda

enum class Sinal(val descricao: String) {
    CONVULSAO_OU_ECLAMPSIA("Convulsão ou eclâmpsia"),
    INSTABILIDADE_HEMODINAMICA("Instabilidade hemodinâmica"),
    HEMORRAGIA_GRAVE("Hemorragia grave"),
    PROLAPSO_CORDAO("Prolapso de cordão"),
    BRADICARDIA_FETAL_GRAVE("Bradicardia fetal grave"),
    IMINENCIA_ECLAMPSIA("Sinais de iminência de eclâmpsia"),
    CEFALEIA_INTENSA("Cefaleia intensa"),
    ALTERACOES_VISUAIS("Alterações visuais ou escotomas"),
    DOR_EPIGASTRICA("Dor epigástrica"),
    SANGRAMENTO_MODERADO_OU_INTENSO("Sangramento moderado ou intenso"),
    REDUCAO_MOVIMENTOS_FETAIS_RELEVANTE("Redução ou ausência de movimentos fetais relevante para a IG e o contexto"),
    SUSPEITA_PERDA_LIQUIDO("Suspeita de perda de líquido amniótico"),
    TRABALHO_PARTO_ATIVO("Trabalho de parto ativo"),
    FEBRE_RELEVANTE("Febre avaliada no contexto clínico")
}

data class DadosClinicos(
    val paSistolica: Int?,
    val paDiastolica: Int?,
    val frequenciaCardiaca: Int?,
    val temperatura: Double?,
    val sinais: Map<Sinal, EstadoClinico>,
    val tipoDemanda: TipoDemanda?
)
