package com.obstetricia.domain.enums

enum class ClassificacaoRisco(val prioridade: Int, val descricao: String, val tempoAlvoMinutos: Int) {
    VERMELHO(1, "Atendimento imediato", 0),
    LARANJA(2, "Muito urgente", 15),
    AMARELO(3, "Urgente", 30),
    VERDE(4, "Pouco urgente", 120),
    AZUL(5, "Não urgente", 240)
}

enum class EstadoClinico { PRESENTE, AUSENTE, DESCONHECIDO }
enum class TipoDemanda { ADMINISTRATIVA, ROTINA_SEM_QUEIXA_AGUDA, QUEIXA_LEVE_ESTAVEL, OUTRA }
