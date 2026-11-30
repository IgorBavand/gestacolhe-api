# Gestacolhe

Protótipo de apoio à decisão para profissionais de enfermagem obstétrica. Use dados sintéticos até que as regras sejam formalmente validadas pelos responsáveis clínicos e pelo protocolo institucional. O resultado é uma sugestão para revisão profissional presencial.

## Execução local

Pré-requisitos: JDK 21 e acesso ao Gradle Plugin Portal e ao Maven Central para a primeira compilação. O Wrapper usa Gradle 8.11.1. O projeto fixa Kotlin 2.3.10, Spring Boot 3.5.14, Koog 1.3.0 e Springdoc 2.8.13.

```bash
cp .env.example .env
set -a
. ./.env
set +a
./gradlew clean build
./gradlew bootRun
```

`./gradlew test` executa a suíte sem chamadas reais ao provedor. Para usar o agente, configure `OPENAI_API_KEY` no ambiente. Os modelos devem constar no catálogo OpenAI do Koog e oferecer chamada de ferramentas e saída com esquema JSON. Sem chave, a triagem retorna os resultados determinísticos e sinaliza a indisponibilidade da IA.

```bash
docker compose up --build
```

O Compose publica na interface local. Use `docker compose config --quiet` para validar a configuração sem imprimir variáveis sensíveis. Se carregar um protocolo externo no contêiner, monte-o somente para leitura e aponte `PRENATAL_PROTOCOL` para `file:/caminho/no/container.json`.

| Recurso | Endereço padrão |
|---|---|
| Triagem | `POST /api/v1/obstetricia/triagem` |
| Swagger UI | [localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html) |
| OpenAPI JSON | [localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs) |

## Requisições sintéticas

Cefaleia e alterações visuais com PA 150/95 mmHg, registradas nos campos estruturados para que a regra candidata laranja seja acionada.

```bash
curl -sS http://localhost:8080/api/v1/obstetricia/triagem \
  -H 'Content-Type: application/json' \
  -d '{
    "queixaPrincipal":"Cefaleia intensa",
    "dumIso":"2026-05-10",
    "paSistolica":150,"paDiastolica":95,
    "frequenciaCardiaca":92,"temperatura":36.7,
    "sinaisClinicos":{"CEFALEIA_INTENSA":"PRESENTE","ALTERACOES_VISUAIS":"PRESENTE"}
  }'
```

A IG varia com o relógio do servidor. Em 2026-11-30, o exemplo retorna 29 semanas e 1 dia, DPP 2027-02-14 e `DISPENSADO_POR_PRIORIDADE`. Atualize a DUM para testes em outras datas. Para observar a geração ou o fallback, use um caso sem critério vermelho ou laranja.

```bash
curl -sS http://localhost:8080/api/v1/obstetricia/triagem \
  -H 'Content-Type: application/json' \
  -d '{"queixaPrincipal":"Desconforto leve relatado","temperatura":36.7}'
```

A API usa datas ISO, pressão em mmHg, frequência em bpm e temperatura em °C. `queixaPrincipal` é obrigatória. `sinaisClinicos` usa chaves do enum `ClinicalSign` e valores `PRESENTE`, `AUSENTE` ou `DESCONHECIDO`. `historicoPreNatal` usa IDs do protocolo e valores `REALIZADO`, `NAO_REALIZADO` ou `DESCONHECIDO`. As ações de repetição têm IDs próprios. Inconsistências retornam HTTP 400. Corpos limitados a 16 KiB retornam HTTP 413 quando excedem o limite. A resposta fornece `X-Request-Id` para correlação técnica.

## Arquitetura

```mermaid
flowchart LR
  U[Frontend Angular ou mobile] -->|HTTP JSON| C[Controller WebFlux]
  C --> S[TriageService]
  S --> K[Domínio Kotlin]
  S -->|Chamada suspend| A[AIAgent Koog]
  A --> T[ToolRegistry com três ToolSets]
  K -->|Resultados do atendimento| T
  A -->|HTTPS| L[OpenAI]
```

```mermaid
sequenceDiagram
  participant F as Frontend
  participant S as Controller e TriageService
  participant K as Domínio Kotlin
  participant A as Koog
  participant L as OpenAI
  F->>S: POST de triagem
  S->>K: Validar datação e calcular risco e checklist
  K-->>S: Resultados determinísticos
  alt Vermelho ou laranja
    S-->>F: JSON imediato com SBAR determinístico
  else Demais resultados
    S->>A: Contexto isolado e ferramentas de consulta
    A->>L: Prompt limitado e ferramentas autorizadas
    opt Consulta a resultado determinístico
      A->>A: Executa ToolSet do atendimento
      A->>L: Resultado da ferramenta
    end
    A-->>S: JSON ou indicação de falha
    S-->>F: JSON com rascunho assistido ou fallback
  end
```

- `domain` contém datação, classificação, modelos e protocolo pré-natal. `application` combina os resultados. `api` contém o contrato e os erros.
- `agent` configura o agente embarcado e valida o JSON recebido. Cada atendimento tem execução e registro próprios. O backend redige Avaliação e Recomendação do SBAR e fornece os resultados clínicos determinísticos da execução. O agente rascunha Situação, Breve Histórico e perguntas.
- `tools` publica consultas somente leitura ao resultado já calculado de cada atendimento. O modelo invoca as ferramentas sem fornecer datas ou alterar sinais. `config` centraliza configuração, CORS e OpenAPI.
- O timeout cobre toda a execução do agente. O cliente Koog permite até duas tentativas por chamada em falhas transitórias. O limite de iterações restringe o grafo e `LLM_MAX_OUTPUT_TOKENS` limita a geração por chamada.

## Regras clínicas e fontes

A versão de risco `candidato-1.0.0` corresponde às regras fornecidas para este protótipo. O manual serve como referência a revisar com a instituição. Qualquer mudança de configuração clínica requer revisão e nova versão. [Manual de Acolhimento e Classificação de Risco em Obstetrícia, Ministério da Saúde, 2017](https://bvsms.saude.gov.br/bvs/publicacoes/manual_acolhimento_classificacao_risco_obstetricia_2017.pdf)

| Cor candidata | Alvo | Critérios do protótipo |
|---|---:|---|
| Vermelho | 0 min | Convulsão/eclâmpsia, instabilidade hemodinâmica, hemorragia grave, prolapso de cordão, bradicardia fetal grave |
| Laranja | 15 min | PA ≥160 sistólica ou ≥110 diastólica, iminência de eclâmpsia, PA ≥140 ou ≥90 com cefaleia intensa, alteração visual ou dor epigástrica, sangramento moderado/intenso ou redução de movimentos relevante |
| Amarelo | 30 min | PA ≥140 sistólica ou ≥90 diastólica em faixa subgrave, perda suspeita de líquido, trabalho de parto ativo ou febre |
| Verde | 120 min | Queixa leve e estável, medidas preenchidas e todos os sinais explicitamente ausentes |
| Azul | 240 min | Demanda administrativa ou de rotina, medidas preenchidas e todos os sinais explicitamente ausentes |

O critério de maior prioridade prevalece e a resposta enumera critérios e lacunas. Sem evidência de urgência e com lacunas ou contexto insuficiente, o resultado é `INCONCLUSIVA`. Texto livre não aciona classificação. A relevância dos movimentos fetais e a gravidade de sangramento, bradicardia, instabilidade e trabalho de parto são avaliações estruturadas fornecidas pelo profissional. O limiar de febre de 38 °C é uma configuração candidata, e sinais associados podem ter prioridade maior. Uma prioridade sugerida com dados ausentes pode mudar após avaliação completa.

A datação usa `Clock` com fuso configurável. IG por DUM é a diferença em dias até a referência, e a DPP é DUM + 280 dias. Por ultrassom, a IG atual soma os dias desde o exame à IG registrada e a DPP soma 280 menos a IG registrada em dias à data do exame. Datas futuras, ultrassom incompleto e IG fora de 0 a 45 semanas e 6 dias são inválidos para o protótipo. Qualquer diferença entre os métodos é mostrada com ambas as estimativas e sem escolha automática da IG/DPP principal. Essa é uma decisão conservadora do protótipo, sujeita a validação por protocolo de datação.

O catálogo `prenatal-br-2026.1` é carregado de [prenatal-2026.json](src/main/resources/protocols/prenatal-2026.json) ou de arquivo local configurado. As janelas são por semana completa. Quando ambos os métodos divergem, o checklist por IG inclui somente as janelas que abrangem as duas estimativas. Itens condicionais, como TOTG e estreptococo do grupo B, pedem confirmação de indicação. A ausência de histórico fica explícita. As fontes registradas em cada item descrevem os rastreios, suas condições de oferta e os calendários vacinais. [Caderneta Brasileira das Gestantes, Ministério da Saúde](https://www.gov.br/saude/pt-br/assuntos/saude-de-a-a-z/s/saude-da-mulher/publicacoes/caderneta-brasileira-das-gestantes.pdf) · [Linha de Cuidado do Pré-Natal de Baixo Risco, Ministério da Saúde](https://linhasdecuidado.saude.gov.br/portal/pre-natal-baixo-risco/unidade-de-atencao-primaria/planejamento-terapeutico/) · [Calendário Nacional de Vacinação da Gestante, edição 2026](https://www.gov.br/saude/pt-br/vacinacao/arquivos/calendario-nacional-de-vacinacao-gestante/view)

## Dados sensíveis e implantação clínica

O contrato dispensa nome, CPF, endereço e prontuário. Dados de saúde vinculáveis continuam sensíveis. Use apenas texto clínico sintético no protótipo e evite identificadores em campos livres. O agente recebe queixa, sintomas e contexto clínico selecionado, com consultas de leitura aos resultados. Observações livres e identificadores técnicos ficam fora do prompt. A aplicação desativa logs de Koog/Ktor, evita registros de payloads e marca as respostas da API como `no-store`. O texto recebido fica em mensagem de usuário, a resposta tem contrato fechado e o modelo tem acesso somente às ferramentas autorizadas. Prompt injection e reprodução de dados inseridos em texto livre ainda exigem revisão humana e testes adversariais.

Antes de operação clínica, a instituição precisa validar protocolos e interface com enfermagem, definir autenticação e autorização por papel e unidade, TLS de entrada, gestão de segredos e limites por usuário, auditoria de acesso com proteção e retenção controlada, e avaliação de segurança, privacidade e conformidade. A avaliação deve abranger base legal, compartilhamento com o provedor, transferência internacional, retenção, descarte, resposta a incidentes e revisão dos registros SBAR. Controle o acesso ao Swagger em ambientes expostos.

## Referências técnicas e evolução

- [Koog 1.3.0](https://github.com/JetBrains/koog/releases/tag/1.3.0)
- [Agentes Koog](https://docs.koog.ai/agents/)
- [Ferramentas anotadas](https://docs.koog.ai/tools/annotation-based-tools/)
- [Resiliência de chamadas ao LLM](https://docs.koog.ai/prompts/handling-failures/)
- [Compatibilidade Springdoc](https://springdoc.org/v2/)

Evoluções possíveis incluem um adaptador Gemini, datação institucional por faixa de IG, avaliação de cobertura e qualidade do SBAR com casos sintéticos e um fluxo de revisão profissional.
