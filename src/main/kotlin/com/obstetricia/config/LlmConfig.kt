package com.obstetricia.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("llm")
class LlmConfig(
    val provider: String = "openai",
    val openaiApiKey: String = "",
    val model: String = "gpt-4.1-mini",
    val timeoutSeconds: Long = 30,
    val maxIterations: Int = 10,
    val maxOutputTokens: Int = 600
) {
    init {
        require(provider == "openai") { "Provedor LLM não suportado." }
        require(timeoutSeconds in 1..120)
        require(maxIterations in 1..20)
        require(maxOutputTokens in 128..1500)
    }
}
