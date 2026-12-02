# Guia de construção do frontend do Gestacolhe

O Gestacolhe é um portal interno de acolhimento obstétrico. Sua tela principal é a fila da unidade, onde a equipe encontra a próxima ação, identifica em qual atendimento está trabalhando e acompanha o que já foi registrado. A interface deve funcionar bem em estações compartilhadas, tablets e celulares, com textos em português brasileiro e nomes de código em inglês.

O primeiro frontend cobre a equipe da unidade. Use dados sintéticos na construção e nos testes. O portal da paciente fica para uma fase posterior.

## 1. Fluxo principal

```mermaid
flowchart LR
    A[Entrar com conta institucional] --> B[Selecionar unidade]
    B --> C[Fila de atendimentos]
    C --> D[Buscar ou cadastrar paciente]
    D --> E[Abrir atendimento]
    E --> C
    C --> F[Assumir atendimento]
    F --> G[Registrar triagem]
    G --> H[Conferir classificação sugerida]
    H --> I[Revisar e aprovar SBAR]
    H --> J[Encerrar atendimento]
    I --> J
```

A recepção usa as ações disponíveis aos perfis atuais. O backend tem dois perfis de unidade, `ADMIN` e `CLINICIAN`. Ambos podem cadastrar pacientes, abrir atendimentos e consultar a fila. A triagem e o SBAR são do perfil assistencial. A gestão de profissionais e dos respectivos vínculos é administrativa. O acesso assistencial começa após ativação do vínculo.

## 2. Telas e decisões de experiência

| Tela | Elementos e comportamento |
|---|---|
| **Entrar** | Marca Gestacolhe, nome do serviço e botão **Entrar com conta institucional**. Após o retorno do provedor, carregar o perfil e as unidades. Com uma unidade ativa, entrar direto na fila. Com várias, mostrar um seletor. Sem vínculo, explicar como solicitar acesso à administração. |
| **Fila** | Mostrar unidade ativa, última atualização e ação **Abrir atendimento**. Usar abas por estado com nomes claros. Para cada item, exibir horário de abertura, tempo de espera, estado e ação disponível. O backend entrega a fila em ordem de abertura dentro de cada estado. Preservar essa ordem e a posição de rolagem durante atualizações. |
| **Pacientes** | Buscar pelo nome com atraso breve na digitação, cancelar buscas antigas e paginar. Mostrar nome e data de nascimento para confirmar a paciente correta. Diferenciar lista vazia de busca sem resultados. Oferecer **Cadastrar paciente** após a busca. Concluir o cadastro com a opção **Abrir atendimento**. |
| **Atendimento** | Exibir paciente, unidade e estado em um cabeçalho persistente. Organizar o conteúdo em visão geral, avaliações e SBAR. Mostrar **Assumir atendimento** quando disponível. Se outra pessoa assumir enquanto a tela estiver aberta, atualizar o estado e preservar a posição da interface. |
| **Triagem** | Agrupar em queixa, sinais vitais, sinais estruturados e datação. Manter a ação **Registrar triagem** acessível sem cobrir campos ou mensagens. Mostrar a avaliação sugerida, os sinais de alerta e os dados ausentes assim que a resposta chegar. |
| **SBAR** | Exibir Situação, Breve Histórico, Avaliação e Recomendação como quatro campos nomeados. Mostrar a versão atual e o estado do registro. Oferecer **Salvar rascunho**, **Gerar rascunho com IA** e **Aprovar SBAR** conforme permissões e estado. A autorização da aprovação deve ser explícita. Um registro aprovado é exibido em leitura. |
| **Pré-natal** | Mostrar os itens do histórico por gestação e separar **Avaliar indicação**, **Histórico desconhecido**, **Realizado informado** e **Pendência confirmada**. O atendimento seleciona a gestação pelo UUID mantido pelo cliente. O backend atual consulta itens de um ciclo conhecido e não oferece listagem de gestações. |
| **Equipe** | Listar profissionais e indicar vínculo ativo ou inativo com rótulo e ícone. Orientar o administrador a usar o identificador da conta institucional (`sub`) e conferir o registro no conselho antes de ativar o perfil assistencial. |

Mapeie `WAITING` como **Em espera**, `IN_TRIAGE` como **Em triagem**, `TRIAGED` como **Triado** e `CLOSED` como **Encerrado**. Tempo de espera e tempo-alvo de uma avaliação são informações distintas. A resposta da fila contém `patientId`, sem o nome e sem a cor clínica. Quando for necessário mostrar o nome, busque apenas os cadastros dos itens visíveis e descarte os resultados ao trocar de unidade ou sair. Mantenha a fila legível mesmo enquanto esses dados carregam.

### Formulário e resultado da triagem

- **Sinais estruturados.** Use controles com as opções **Presente**, **Ausente** e **Desconhecido**. Inicialize como desconhecido e mantenha visíveis os sinais de alerta relevantes. A seleção explícita evita que um campo em branco seja registrado como ausência.
- **Medidas.** Identifique PA sistólica e diastólica em mmHg, frequência cardíaca em bpm e temperatura em °C. Aceite vírgula na digitação da temperatura e envie número JSON. Mostre datas como `dd/mm/aaaa` e envie `yyyy-MM-dd`. Ao informar ultrassom anterior, agrupe data, semanas e dias do exame.
- **Texto clínico.** Use rótulos permanentes e instruções curtas. Na queixa e nas observações, peça somente informações clínicas necessárias. Não reaproveite automaticamente nome e data de nascimento nesses campos.
- **Resultado.** Mostre **Classificação sugerida**, justificativa, tempo-alvo do protocolo, alertas e dados faltantes. A decisão profissional, quando registrada, tem seu próprio rótulo. A API recebe a decisão ao registrar uma avaliação; se houver divergência, pede justificativa. A interface pode usar o endpoint avulso como prévia antes do registro, indicando que a avaliação será recalculada no envio definitivo. Uma decisão posterior deve entrar como reavaliação, preservando a anterior.
- **Datação divergente.** Mostre DUM e ultrassom em blocos paralelos com a diferença em dias e a mensagem **Datação requer revisão**. Quando o backend retorna IG ou DPP principal nula, exiba as estimativas disponíveis.
- **IA.** Trate `CONCLUIDO` como **Rascunho assistido disponível**, `INDISPONIVEL` como **IA indisponível. Resultado clínico disponível.** e `DISPENSADO_POR_PRIORIDADE` como **Resultado disponível. Gere o rascunho depois, se necessário.** Exiba o texto como rascunho antes da aprovação. A tela mantém a classificação sugerida em destaque mesmo quando o SBAR está sendo gerado.

## 3. Identidade visual e ícones

Use uma base clara com verde-petróleo nas ações primárias, superfícies neutras e texto escuro. Reserve cores saturadas para alertas e use espaço em branco para facilitar a leitura em plantão. Sugestão inicial de tokens para CSS:

| Token | Valor inicial | Uso |
|---|---|---|
| `--color-canvas` | `#F4F7F6` | Fundo das telas |
| `--color-surface` | `#FFFFFF` | Formulários, listagens e painéis |
| `--color-ink` | `#172A2A` | Texto principal |
| `--color-muted` | `#4B6060` | Informação secundária |
| `--color-primary` | `#155E63` | Botão primário e navegação ativa |
| `--color-focus` | `#1D4ED8` | Anel de foco com afastamento |

Use **Atkinson Hyperlegible Next** ou **Inter** com fallback para a fonte do sistema. Comece com 16 px no corpo, 14 px em metadados e números tabulares para tempos e sinais vitais. Priorize botões de pelo menos 44 × 44 px nas ações comuns. Verifique contraste, foco visível e leitura com zoom de 200%. Use WCAG 2.2 AA como alvo de verificação. [WCAG 2.2, W3C](https://www.w3.org/TR/WCAG22/)

Use uma coleção de ícones de traço consistente, como Lucide, com 20 px como tamanho padrão. Ícones acompanham rótulos em ações de trabalho. Ícones decorativos ficam fora da árvore de acessibilidade e botões que mostram só um ícone têm nome acessível.

| Local | Ícone sugerido | Texto visível |
|---|---|---|
| Fila | `ListOrdered` | Fila |
| Cadastro de pacientes | `Users` | Pacientes |
| Gestão de profissionais | `UserRoundCog` | Equipe |
| Abrir atendimento | `Plus` | Abrir atendimento |
| Sinais vitais | `Activity` | Sinais vitais |
| Datação gestacional | `CalendarDays` | Datação gestacional |
| Pré-natal | `ListChecks` | Pré-natal |
| SBAR | `ClipboardList` | Registro SBAR |
| Geração assistida | `Sparkles` | Gerar rascunho com IA |
| Aprovação | `CircleCheck` | Aprovar SBAR |
| Expiração da sessão | `LockKeyhole` | Entrar novamente |

Represente risco com **cor, rótulo e ícone**. Use superfícies claras para os selos e texto escuro com contraste medido.

| Resultado | Rótulo | Ícone |
|---|---|---|
| Vermelho | Atendimento imediato | `OctagonAlert` |
| Laranja | Muito urgente | `TriangleAlert` |
| Amarelo | Urgente | `Clock` |
| Verde | Pouco urgente | `CircleMinus` |
| Azul | Não urgente | `Info` |
| Inconclusiva | Classificação inconclusiva | `CircleHelp` |

No desktop, use navegação lateral e uma área principal de trabalho. No celular, use menu compacto, listas verticais e formulários de uma coluna. Em ambos, informe a unidade ativa e mantenha as ações críticas dentro do campo de visão sem esconder o foco do teclado. Reserve imagens de marca para a tela de acesso. Na triagem, a atenção deve ir para os dados e para a próxima ação.

## 4. Integração e arquitetura Angular

Use Angular e TypeScript com componentes standalone, Reactive Forms e carregamento de funcionalidades por rota. Mantenha texto de interface e máscaras no frontend e resultados clínicos sob responsabilidade da API. Use nomes de arquivo, tipos e funções em inglês.

```text
frontend/src/app/
  core/                 session, unit context, API client, error handling
  layout/               application shell, navigation, unit selector
  features/
    queue/              waiting and active encounters
    patients/           search, registration, prenatal history
    encounters/         encounter timeline and actions
    triage/             structured assessment and result
    sbar/               draft editor and approval
    staff/              professional registration and memberships
  shared/               form fields, status badges, dialogs, empty states
```

O contrato HTTP está em `/v3/api-docs` e o Swagger em `/swagger-ui.html`. Use tipos a partir do contrato ou mantenha DTOs TypeScript revisados junto ao backend. Preserve tanto os nomes em inglês nos endpoints novos quanto os campos em português do payload clínico, como `queixaPrincipal`, `paSistolica` e `sinaisClinicos`. Use a sessão e a unidade como chave do estado de cada tela.

| Operação | API atual, com prefixo `/api/v1` |
|---|---|
| Sessão e unidades | `GET /me`, `GET /units` |
| Gestão da equipe | `GET` ou `POST /units/{unitId}/professionals`, `PUT /units/{unitId}/professionals/{professionalId}/membership` |
| Cadastro e busca | `GET` ou `POST /units/{unitId}/patients`, `GET` ou `PUT /units/{unitId}/patients/{patientId}` |
| Fila e atendimento | `GET` ou `POST /units/{unitId}/encounters`, `GET /units/{unitId}/encounters/{encounterId}` |
| Ações do atendimento | `POST .../encounters/{encounterId}/claim`, `POST .../encounters/{encounterId}/close` |
| Triagem | `POST .../encounters/{encounterId}/triages`, com `Idempotency-Key` e corpo com `clinicalData` |
| Prévia avulsa | `POST /obstetricia/triagem`, com o payload clínico direto |
| SBAR | `GET` ou `PUT .../triages/{triageId}/sbar`, `POST .../sbar/generate`, `POST .../sbar/approve` |
| Histórico pré-natal | `GET .../patients/{patientId}/prenatal-cycles/{cycleId}/items`, `PUT .../items/{itemId}` |

Os caminhos abreviados herdam os segmentos da unidade, do atendimento ou da paciente. Use o [README do backend](../README.md#fluxo-assistencial-em-postgresql) para os caminhos completos e exemplos.

- Login via OIDC com Authorization Code e PKCE. Use o token de acesso apenas nas chamadas à origem autorizada da API. Guards organizam a navegação e a API verifica a permissão efetiva por unidade. O frontend não recebe a chave do provedor de IA.
- Ao registrar uma triagem, gere um UUID por tentativa lógica e mantenha **a mesma chave e o mesmo corpo** quando a conexão cair antes da resposta. Se a equipe corrigir os dados e fizer um novo envio, gere outra chave. Bloqueie cliques repetidos enquanto houver um envio ativo.
- Para salvar, gerar ou aprovar o SBAR, envie a versão atual. Ao receber HTTP 409, recarregue a versão do servidor e preserve o texto local em memória para comparação. A equipe decide se reaplica a edição.
- Mantenha dados de pacientes e rascunhos fora de armazenamento persistente do navegador, cache offline, URLs, analytics e relatórios de falha. Ao sair ou trocar de unidade, descarte os dados carregados. Renderize o rascunho da IA como texto.

## 5. Estados de espera, falha e confirmação

| Estado | Comportamento |
|---|---|
| Carregamento inicial | Reserve espaço para a lista ou o formulário. Identifique visualmente a área que está carregando. |
| Atualização de fila | Mantenha a lista anterior com horário da última atualização. Em falha de rede, mostre que os dados podem estar desatualizados e ofereça **Atualizar fila**. Evite mover o foco a cada atualização. |
| Validação HTTP 400 | Mostre o erro junto ao campo e um resumo no topo. O resumo deve apontar para o primeiro campo inválido e manter os dados preenchidos. Quando a API não indicar campo, mostre a mensagem junto à ação de envio. |
| Sessão expirada ou acesso negado | Em 401, ofereça **Entrar novamente** pelo provedor. Em 403, indique se a ação exige um perfil diferente e dê um caminho para voltar à fila. |
| Conflito HTTP 409 | Informe a ação que mudou. Para atendimento assumido por outra pessoa, atualize o responsável se disponível e ofereça **Voltar à fila**. Para SBAR, preserve a edição local em memória. |
| Rede interrompida no envio | Use **Não foi possível confirmar o registro.** Ofereça **Tentar novamente** com a chave de idempotência original e mantenha o botão indisponível durante a tentativa em curso. |
| IA indisponível | Mantenha a avaliação determinística, permita revisar o texto disponível e ofereça geração posterior quando aplicável. |
| Registro ou aprovação concluída | Confirme na própria tela. Use `aria-live="polite"` para estados de sucesso e anuncie alertas críticos quando aparecerem. Mostre `X-Request-Id` em detalhes técnicos de erros, quando disponível. |

## 6. Ordem de implementação

1. **Estrutura e login.** Configure rotas, tema, tokens, ícones, OIDC, sessão e seleção de unidade. Valide troca de unidade e encerramento de sessão.
2. **Pacientes e fila.** Implemente busca, cadastro, abertura e atribuição. Valide o fluxo em desktop e celular com contas sintéticas de ambos os perfis.
3. **Triagem persistida.** Construa o formulário, o resultado, o tratamento de lacunas e o reenvio seguro. Exercite casos crítico, inconclusivo e sem IA.
4. **SBAR e pré-natal.** Implemente edição, geração posterior, aprovação, conflito de versão e consulta por gestação.
5. **Equipe e revisão de uso.** Finalize a gestão de vínculos e observe profissionais executando um roteiro sintético. Ajuste rótulos e navegação nos pontos de hesitação.

### Critérios de aceite da demonstração

- [ ] Um administrador cadastra um profissional, ativa o vínculo, encontra uma paciente e abre um atendimento.
- [ ] Um profissional assume o atendimento, registra uma triagem, encontra os sinais e lacunas da avaliação e aprova um SBAR.
- [ ] Uma falha de IA preserva a avaliação determinística e permite seguir o fluxo.
- [ ] Uma sessão de outra unidade não vê atendimentos ou pacientes da unidade atual.
- [ ] Uma falha de rede durante o envio é recuperável sem duplicar a triagem.
- [ ] Duas sessões disputando o mesmo atendimento ou alterando o mesmo SBAR recebem estados coerentes.
- [ ] Login, busca, preenchimento e aprovação são concluídos só com teclado. Rótulos e estados são compreensíveis sem depender de cor.
- [ ] O fluxo funciona com zoom de 200% e em tela estreita sem exigir rolagem horizontal para as ações principais.
