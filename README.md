# Gestacolhe

Backend do Gestacolhe, uma plataforma de atendimento virtual inicialmente voltada a gestantes. A API Kotlin com Spring Boot WebFlux atende o portal da paciente e a equipe clínica. O PostgreSQL guarda cadastros, atendimentos, avaliações e prescrições. OIDC autentica os usuários, Twilio Video fornece as salas e pdfme gera os PDFs no servidor.

O portal da paciente reúne fila de urgência, videochamada, histórico de consultas e download de receitas. O profissional atende por vídeo, registra sintomas e informações clínicas e revisa a prescrição antes de finalizar a consulta. O módulo de triagem obstétrica também oferece classificação de risco e apoio à elaboração de registros clínicos. Rascunhos assistidos por IA passam por revisão profissional. Use dados sintéticos até a validação clínica e institucional.

- [Configuração de vídeo e roteiro de teleatendimento](docs/telecare.md)
- [Guia de integração com o frontend](docs/frontend-guide.md)
- [Guia de melhorias e próximas funcionalidades](docs/system-improvement-guide.md)

## Execução local

Use JDK 21, Docker Compose para o PostgreSQL local e um provedor OIDC para autenticar a equipe. Copie `.env.example` para `.env` e configure:

- `DATABASE_PASSWORD` com a senha do PostgreSQL. O Compose cria o banco `gestacolhe` e publica a porta apenas na interface local. Ajuste `DATABASE_URL` ao usar outra instância.
- `OIDC_ISSUER_URI` com o emissor real do token de acesso e `OIDC_AUDIENCE` com a audiência que o provedor inclui em `aud`. Ao executar o backend no Compose, o endereço do emissor precisa ser acessível de dentro do contêiner.
- `BOOTSTRAP_ADMIN_SUBJECT` com o valor exato de `sub` da conta administrativa autenticada nesse provedor. Na primeira inicialização, a aplicação cria a unidade e o vínculo administrativo. A mesma unidade não é recriada nem tem seus acessos reativados no restart. Remova o valor de bootstrap do ambiente após a provisão inicial.
- `TWILIO_ACCOUNT_SID`, `TWILIO_API_KEY_SID` e `TWILIO_API_KEY_SECRET` para usar a videochamada. Vincule as contas OIDC da paciente e do médico conforme o [guia de teleatendimento](docs/telecare.md).
- `OPENAI_API_KEY` se quiser gerar rascunhos com IA. Sem chave, o registro inicial usa o SBAR determinístico.

```bash
docker compose up -d postgres
set -a
. ./.env
set +a
./gradlew clean build
./gradlew bootRun
```

Para gerar os PDFs de receita no backend local, instale Node.js 20 ou superior e execute
`npm ci --prefix pdf` a partir da raiz do repositório. A API usa `node` no PATH
e o diretório `pdf` por padrão. Configure `PRESCRIPTION_PDF_NODE` ou
`PRESCRIPTION_PDF_DIRECTORY` para usar outros caminhos.

Para executar o backend e o PostgreSQL em contêineres, use `docker compose up --build`. O Flyway cria o esquema na inicialização. O volume do PostgreSQL conserva os registros entre reinicializações. Use `docker compose config --quiet` para validar o Compose sem imprimir variáveis sensíveis.

O login é feito no provedor OIDC. No frontend, use Authorization Code com PKCE e envie `Authorization: Bearer <access_token>` nas chamadas à API. Perfis e vínculos são consultados no PostgreSQL a partir do `sub` autenticado. Para testar manualmente, exporte `ADMIN_TOKEN` e `CLINICIAN_TOKEN` com os tokens de acesso das duas contas de teste. No Swagger, use **Authorize** com o token.

## Testes e referência da API

A suíte normal usa dados sintéticos e substitui os componentes externos nos testes HTTP. Para executar também o cenário de persistência, aponte `TEST_DATABASE_URL`, `TEST_DATABASE_USER` e `TEST_DATABASE_PASSWORD` para um banco PostgreSQL descartável e execute `./gradlew test`. O cenário aplica as migrações e grava registros sintéticos de teste. Instale também as dependências do diretório `pdf` para os testes de geração de receita.

| Recurso | Endereço padrão |
|---|---|
| Triagem | `POST /api/v1/obstetricia/triagem` |
| Swagger UI | [localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html) |
| OpenAPI JSON | [localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs) |

## Fluxo assistencial em PostgreSQL

As rotas abaixo usam `/api/v1`. As operações de unidade ficam em `/units/{unitId}`. O perfil `ADMIN` gerencia profissionais e o cadastro inicial do atendimento. O perfil `CLINICIAN` registra avaliações, acompanha o pré-natal e revisa o SBAR. Ambos podem cadastrar pacientes e consultar a fila de sua unidade.

| Método e rota | Uso |
|---|---|
| `GET /me`, `GET /units` | Identidade autenticada e vínculos ativos |
| `POST /units/{unitId}/professionals` | Cadastrar o profissional pelo `sub` de uma conta já criada no provedor |
| `GET /units/{unitId}/professionals` | Listar profissionais da unidade |
| `PUT /units/{unitId}/professionals/{id}/membership` | Alterar perfil e ativar ou desativar vínculo |
| `POST /units/{unitId}/patients`, `GET /units/{unitId}/patients?search=...` | Cadastrar e buscar pacientes |
| `GET` ou `PUT /units/{unitId}/patients/{id}` | Consultar ou corrigir cadastro |
| `POST /units/{unitId}/encounters`, `GET /units/{unitId}/encounters?status=WAITING` | Abrir atendimento e consultar fila |
| `GET /units/{unitId}/encounters/{id}` | Consultar atendimento e avaliações registradas |
| `POST /units/{unitId}/encounters/{id}/claim` | Assumir atendimento em espera |
| `POST /units/{unitId}/encounters/{id}/triages` | Registrar avaliação ou reavaliação |
| `POST /units/{unitId}/encounters/{id}/close` | Encerrar atendimento triado |
| `GET` ou `PUT /units/{unitId}/encounters/{id}/triages/{triageId}/sbar` | Consultar ou editar rascunho |
| `POST .../sbar/approve`, `POST .../sbar/generate` | Aprovar versão ou gerar novo texto com IA |
| `GET /units/{unitId}/patients/{id}/prenatal-cycles/{cycleId}/items` | Consultar histórico de uma gestação |
| `PUT /units/{unitId}/patients/{id}/prenatal-cycles/{cycleId}/items/{itemId}` | Registrar situação de um item na gestação |

1. Entre como administrador e use `GET /me` para obter o ID da unidade. Cadastre o profissional com `identitySubject`, `displayName`, `council`, `registration` e `registrationRegion`. O vínculo começa inativo. Após conferir o registro, envie `{"role":"CLINICIAN","active":true}` ao endpoint de vínculo.
2. Busque a paciente para verificar duplicidades. Cadastre com `{"fullName":"Paciente sintética","birthDate":"1995-01-01"}`. Abra o atendimento com `{"patientId":"<uuid>"}`.
3. Entre como profissional assistencial, assuma o atendimento com `POST .../claim` e registre a triagem. O cabeçalho `Idempotency-Key` recebe um UUID novo por avaliação. Em caso de retry da mesma avaliação, reenvie a mesma chave e o mesmo corpo. Alterações concorrentes recebem HTTP 409.
4. Confira o SBAR, edite se necessário e aprove a versão retornada. A edição usa `version` e `content` com os campos `situation`, `background`, `assessment` e `recommendation`. A geração posterior e a aprovação recebem `{"version":0}` ou a versão atual. Após aprovação, o rascunho fica bloqueado para edição.

```bash
curl -sS "$BASE_URL/api/v1/units/$UNIT_ID/encounters/$ENCOUNTER_ID/triages" \
  -H "Authorization: Bearer $CLINICIAN_TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H 'Content-Type: application/json' \
  -d '{"clinicalData":{"queixaPrincipal":"Caso sintético","paSistolica":145,"paDiastolica":92}}'
```

Defina `BASE_URL=http://localhost:8080` e os IDs retornados pelas operações anteriores. A decisão profissional é opcional no registro. Para indicar divergência, envie `decision` com a cor e `decisionReason` com a justificativa. A sugestão determinística permanece no histórico. Para usar o histórico pré-natal persistido, informe `prenatalCycleId` na triagem. O cliente mantém um UUID por gestação. Os IDs dos itens seguem o catálogo. Os estados aceitos são `REALIZADO`, `NAO_REALIZADO` e `DESCONHECIDO`.

O PostgreSQL guarda cadastro, fila, avaliações, versão atual do rascunho e metadados de auditoria de acesso. O nome e a data de nascimento do cadastro ficam fora dos dados enviados à IA. O portal usa o vínculo entre a identidade OIDC e o cadastro da paciente para consultar suas unidades, consultas e documentos.

## Teleatendimento e prescrições

1. A paciente seleciona **Entrar na fila** para solicitar atendimento de urgência. O médico assume a consulta e entra na videochamada. O portal avisa a paciente quando ela pode entrar. Se o atendimento ainda estiver em andamento, ambos podem retomar a consulta.
2. O profissional registra sintomas e informações clínicas. O agente pode auxiliar na elaboração do laudo, que passa por revisão do profissional.
3. No formulário de prescrição, o profissional busca itens no catálogo paginado e monta um rascunho com um ou mais medicamentos. **Enviar prescrição** emite a receita e libera o documento para download. O Flyway cria e preenche o catálogo inicial nas migrações V6 e V7.
4. **Encerrar sala** encerra a videochamada e abre a revisão de prescrição. O profissional pode complementar a prescrição nessa etapa. **Finalizar consulta** conclui o atendimento clínico. A API sinaliza essa transição à paciente com `consultationFinalized`.
5. O histórico da paciente reúne as consultas e os PDFs das prescrições emitidas. O médico pode consultar os detalhes dos atendimentos que realizou na unidade.

As rotas abaixo usam o prefixo `/api/v1`. Para um atendimento clínico, use como base `/units/{unitId}/encounters/{encounterId}`.

| Método e rota | Uso |
|---|---|
| `GET /telecare/patient/history` | Histórico paginado da paciente |
| `GET /units/{unitId}/telecare/physician/history` | Histórico do médico na unidade |
| `GET /units/{unitId}/telecare/patient/{id}` | Estado da sala e finalização da consulta |
| `GET /units/{unitId}/telecare/patient/{id}/prescriptions` | Listar receitas emitidas na consulta |
| `GET /units/{unitId}/telecare/patient/{id}/prescriptions/{prescriptionId}/pdf` | Baixar o PDF pela API |
| `GET …/prescriptions/medications` | Buscar medicamentos com paginação |
| `GET` ou `PUT …/prescriptions/draft` | Consultar ou salvar o rascunho |
| `POST …/prescriptions` | Emitir a receita |
| `POST …/close` | Finalizar o atendimento clínico após encerrar a sala |

No Swagger, consulte os parâmetros e contratos completos. O PDF inclui a identificação da unidade, os medicamentos prescritos e a identificação do profissional.

## Requisições sintéticas

Cefaleia e alterações visuais com PA 150/95 mmHg, registradas nos campos estruturados para que a regra candidata laranja seja acionada.

```bash
curl -sS http://localhost:8080/api/v1/obstetricia/triagem \
  -H "Authorization: Bearer $CLINICIAN_TOKEN" \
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
  -H "Authorization: Bearer $CLINICIAN_TOKEN" \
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
- `agent/tools` publica consultas somente leitura ao resultado já calculado de cada atendimento. O modelo invoca as ferramentas sem fornecer datas ou alterar sinais. `config` centraliza configuração, CORS e OpenAPI.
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

A avaliação de triagem dispensa nome, CPF, endereço e prontuário. O cadastro de pacientes guarda nome e data de nascimento em uma tabela separada. Dados de saúde vinculáveis continuam sensíveis. Use apenas texto clínico sintético no protótipo e evite identificadores em campos livres. O agente recebe queixa, sintomas e contexto clínico selecionado, com consultas de leitura aos resultados. Observações livres e identificadores técnicos ficam fora do prompt. A aplicação desativa logs de Koog/Ktor, evita registros de payloads e marca as respostas da API como `no-store`. O texto recebido fica em mensagem de usuário, a resposta tem contrato fechado e o modelo tem acesso somente às ferramentas autorizadas. Prompt injection e reprodução de dados inseridos em texto livre ainda exigem revisão humana e testes adversariais.

Antes de operação clínica, a instituição precisa validar protocolos e interface com enfermagem, validar a configuração de autenticação e autorização por papel e unidade, TLS de entrada, gestão de segredos e limites por usuário, auditoria de acesso com proteção e retenção controlada, e avaliação de segurança, privacidade e conformidade. A avaliação deve abranger base legal, compartilhamento com o provedor, transferência internacional, retenção, descarte, resposta a incidentes e revisão dos registros SBAR. Controle o acesso ao Swagger em ambientes expostos.

## Referências técnicas

- [Koog 1.3.0](https://github.com/JetBrains/koog/releases/tag/1.3.0)
- [Agentes Koog](https://docs.koog.ai/agents/)
- [Ferramentas anotadas](https://docs.koog.ai/tools/annotation-based-tools/)
- [Resiliência de chamadas ao LLM](https://docs.koog.ai/prompts/handling-failures/)
- [Compatibilidade Springdoc](https://springdoc.org/v2/)
