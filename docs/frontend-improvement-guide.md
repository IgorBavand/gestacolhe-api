# Gestacolhe Portal | Guia de evolução da experiência

Este guia parte do portal Angular existente e complementa o [guia inicial de construção](frontend-guide.md). A prioridade é tornar o fluxo seguro e previsível quando a enfermagem alterna entre atendimentos, perde a conexão ou precisa retomar um trabalho. A leitura do código foi feita em `gestacolhe-portal/gestacolhe-portal`. A compilação dos componentes e templates com `ngc -p tsconfig.app.json --noEmit` passou. A análise é estática. O comportamento visual, o login real e as chamadas ao PostgreSQL não foram avaliados em navegador.

## Ponto de partida

O portal já tem autenticação OIDC com PKCE, seleção de unidade, telas condicionadas por perfil, modo de demonstração, busca de pacientes, fila, triagem, SBAR e gestão de equipe. Há tratamentos para reenvio idempotente da triagem, conflito na edição do SBAR e indisponibilidade da IA. O tema claro/escuro, os ícones, o foco visível e o link para pular a navegação formam uma base visual que vale aproveitar.

## Prioridades de implementação

| Prioridade | Entrega | Área |
|---|---|---|
| P0 | Preservar a edição em andamento e resolver envios de resultado incerto | Atendimento, triagem e SBAR |
| P0 | Distinguir indicação clínica, registro de realização e procedência dos dados | Resultado e pré-natal |
| P1 | Simplificar fila, retomada de atendimento e confirmação de identidade | Fila, rotas e cadastro |
| P1 | Tornar acesso e troca de unidade previsíveis | Sessão e navegação |
| P2 | Consolidar componentes visuais e validar acessibilidade em ambos os temas | Layout e componentes compartilhados |

## P0 — Proteger o trabalho em andamento

### Preservar a avaliação e o rascunho em edição

Em `features/encounters/encounter.ts`, a atualização automática roda a cada 15 segundos e pode substituir a avaliação ativa pela primeira da página quando a anterior sai dos resultados. Em `features/sbar/sbar.ts`, uma mudança nos parâmetros dispara nova leitura e reinicia o formulário. A combinação pode trocar a avaliação que a pessoa está revisando enquanto outra sessão adiciona avaliações.

- Separe o ID da avaliação aberta no editor da seleção sugerida pela atualização automática. Enquanto o editor estiver aberto, mantenha o ID e a versão base. Se houver atualização concorrente, mostre **Há novidades neste atendimento** com ação para conferir.
- Proteja a saída de formulários com alterações locais. Ao navegar, trocar de unidade ou mudar a avaliação selecionada, ofereça **Continuar editando** e **Descartar alterações**. Ao sair da sessão, descarte o texto da sessão anterior. O material clínico em edição fica em memória.
- Reaproveite o tratamento de HTTP 409 do SBAR. Mostre a versão do servidor e o texto local lado a lado no desktop, empilhados no celular. Permita reaplicar campos explicitamente. Se o SBAR já foi aprovado, mostre a versão aprovada em leitura e mantenha o texto local acessível até a pessoa confirmar o descarte.
- Defina com a equipe a política de edição após encerramento. O demo bloqueia mutações de SBAR em atendimento encerrado. O serviço real condiciona a atualização à versão, aprovação e perfil, sem checar o encerramento. Se a regra for bloquear, aplique-a na API e no portal.

**Aceite:** uma avaliação nova, atualização da fila ou troca de página da lista não altera silenciosamente o SBAR aberto. Um conflito mantém as duas versões identificadas e a aprovação sempre usa a versão exibida.

### Resolver triagem com envio incerto

Em `features/triage/triage.ts`, a tentativa com falha de rede ou 5xx guarda a chave e o corpo, mas a interface também oferece **Corrigir dados para novo envio**, que limpa essa tentativa. Se o registro anterior tiver sido concluído no servidor, uma nova chave pode criar uma segunda avaliação.

- Na incerteza, priorize **Confirmar registro**. Reenvie a mesma chave e o mesmo corpo. Se o servidor devolver o registro existente, abra o resultado e mostre **Triagem registrada** com o horário.
- Uma falha de validação confirmada libera a correção dos campos. Uma operação incerta continua visível até confirmar o registro ou a pessoa decidir iniciar uma reavaliação de forma explícita.
- Na prévia avulsa, explique que o registro definitivo recalcula a avaliação. Marque a prévia como desatualizada se o formulário mudar. Em classificações divergentes, explique junto à decisão profissional por que a justificativa é necessária.
- Após registrar, leve o foco ao título do resultado. Para alertas retornados, destaque a classificação sugerida, o tempo-alvo e os sinais estruturados. Mantenha a geração do SBAR como ação distinta.

**Aceite:** uma resposta perdida após gravação recupera o mesmo ID. O navegador nunca apresenta uma avaliação incerta como concluída nem cria outra por reenvio automático.

## P0 — Dar significado aos dados clínicos na interface

### Resultado da triagem

`features/triage/result.ts` já distingue sugestão, decisão profissional, divergência de datação e falha da IA. Hoje os dados ausentes aparecem como chaves técnicas, por exemplo `sinaisClinicos.PROLAPSO_CORDAO`, e a tela não exibe o aviso clínico nem a versão do protocolo.

- Apresente o resultado em três áreas. No topo, **Classificação sugerida**, **Tempo-alvo** e **Decisão profissional**, quando registrada. Em seguida, alertas e dados para confirmar. Por último, datação, regras acionadas, versão do protocolo e o aviso clínico retornado pela API.
- Reuse os rótulos dos campos da triagem para traduzir as chaves de dados ausentes. Mostre **Sinais a confirmar** com a contagem e acesso ao detalhe. Preserve a opção **Desconhecido** e a classificação **Inconclusiva**. Trate chaves novas com um estado legível e mantenha o nome técnico disponível em detalhes.
- Use a área de apoio do resultado para perguntas complementares quando a API as fornecer. Exiba a geração assistida como rascunho. Conserve ambas as estimativas quando houver divergência de datação.

### Histórico pré-natal

Em `features/patients/prenatal.ts`, o histórico e o checklist são agrupados no mesmo indicador. Um item histórico com `NAO_REALIZADO` e sem recomendação aplicável no resultado pode aparecer como **Pendência confirmada**. Em `features/encounters/encounter.ts`, a associação entre avaliação e gestação vive em memória. Ao reabrir, a API fornece as avaliações, mas `SavedTriage` não expõe `prenatalCycleId`.

- Mostre **Indicação nesta avaliação** e **Histórico informado** como informações separadas. Para item fora do checklist atual, use **Não realizado informado** se esse for o histórico. Reserve **Pendência confirmada** para o estado retornado pela avaliação. Para itens condicionais, mantenha **Avaliar indicação**.
- Use seleção por nome quando houver itens conhecidos e deixe o código como informação secundária. Transforme o UUID em detalhe técnico com ação **Copiar identificador**. Enquanto a API exigir um UUID de gestação conhecido, permita informá-lo com ajuda contextual e evite sugerir que um UUID recém-gerado confirma a existência de um histórico.
- Para remover a entrada manual de UUID de forma persistente, descreva uma extensão do backend para listar gestações por paciente e expor a referência do ciclo no resultado salvo. Até essa extensão, identifique claramente em qual gestação o histórico foi consultado e só associe uma avaliação quando o vínculo for conhecido.

**Aceite:** um exame fora da recomendação atual com histórico de não realização aparece como registro de histórico. Após recarregar, o portal não associa uma avaliação anterior a uma gestação apenas porque ela foi selecionada.

## P1 — Melhorar fila, navegação e acesso

| Observação no código | Mudança proposta | Aceite |
|---|---|---|
| `app.routes.ts` exige `selectedEncounter` em memória para entrar em `/atendimento`. | Adote rota com ID opaco, como `/unidades/:unitId/atendimentos/:encounterId`. Após login, valide se a unidade pertence a `GET /me` e carregue o atendimento via API. Preserve destino interno autorizado ao entrar novamente, sem colocar nome ou dados clínicos na URL. | Recarregar ou voltar pelo navegador permite reabrir o atendimento após autenticação e validação da unidade. |
| A fila consulta o nome por item visível e ignora erros em `loadName`. Uma consulta ainda em curso pode ser repetida. | Deduplicate chamadas por ID, indique quando o nome está carregando e ofereça retry se falhar. Mantenha metadados e ação acessível. Se o volume justificar, avalie uma projeção mínima da fila no backend, com controle e auditoria por unidade. | Uma falha de consulta ao nome fica explícita. A equipe consegue distinguir itens e a atualização não desloca o foco nem reordena por cor. |
| `queue.ts` exibe horário de abertura apenas em horas e minutos no template. | Mostre data nos atendimentos de dias anteriores e mantenha o tempo de espera distinto de tempo-alvo. Preserve o estado do filtro ao voltar do atendimento. | A equipe distingue o horário de abertura de ontem e o de hoje, inclusive no celular. |
| A tela de pacientes permite criar e abrir atendimento. O backend também oferece atualização cadastral. | Acrescente **Editar cadastro** com `PUT /units/{unitId}/patients/{patientId}`. Mostre nome e nascimento juntos na seleção e na confirmação de abertura. Mantenha a seleção destacada e ofereça **Trocar paciente** no mesmo painel. | É possível revisar a identidade antes de abrir e corrigir o cadastro sem criar uma duplicata. |
| O acesso mantém tokens em memória e faz logout em HTTP 401. O logout do provedor usa a URL base como retorno. | Exiba estado de sessão expirada com ação **Entrar novamente**. Teste o retorno do logout com o cliente OIDC do ambiente. Verifique configuração de redirecionamento e aceite apenas um destino interno validado. Mantenha demonstração claramente marcada e desabilitada em ambientes com dados reais. | OIDC real funciona em login, retorno, troca de unidade, sessão expirada e logout. Uma sessão de outra unidade recebe o estado adequado de falta de acesso. |

As permissões vêm do backend. O administrador pode cadastrar pacientes e abrir atendimentos, além de gerir vínculos. A abertura dos detalhes assistenciais, a triagem e o SBAR exigem perfil assistencial. Mantenha estados da fila e a classificação clínica visualmente distintos. A fila atual entrega horários, IDs e estados, sem cor de risco.

## P2 — Dar acabamento ao portal sem aumentar a carga visual

- **Uma ação principal por contexto.** Na fila, **Abrir atendimento**. No atendimento em espera, **Assumir atendimento**. Na triagem, **Registrar triagem**. No SBAR em revisão, priorize **Salvar rascunho** e habilite **Aprovar SBAR** quando o texto salvo estiver pronto para conferência.
- **Ícones com função.** Use o componente `app-icon` para manter consistência. Associe relógio a espera, prancheta a SBAR, alerta a sinais importantes, cadeado ao acesso e o ícone de geração somente ao texto assistido. Combine rótulo, ícone e cor nos estados de risco. Reserve o vermelho para mensagens que precisam de atenção imediata e mantenha estados informativos visualmente moderados.
- **Leitura no plantão.** Reuse tokens de tipografia e cor, números tabulares para horários e medidas, e margens consistentes entre seções. No desktop, cabeçalho de atendimento com paciente e unidade e espaço de leitura claro. No celular, mantenha rótulos nos cartões e use um rodapé de ação apenas quando ele não cobrir o conteúdo, o foco ou o teclado.
- **Acessibilidade de ponta a ponta.** Teste os dois temas, zoom de 200%, viewport de 320 px, leitor de tela e navegação completa por teclado. Vincule mensagens ao campo, reposicione foco após registro e erros, dê nome a botões de ícone e evite anunciar a cada atualização automática. Valide contraste de texto e controles nos temas existentes. [Referência WCAG 2.2](https://www.w3.org/TR/WCAG22/)

## Ordem de trabalho e verificação

1. **Sprint 1.** Proteja avaliação ativa, rascunho e reenvio da triagem. Amplie os testes existentes de idempotência e conflito com atualização automática, saída de rota e aprovação em sessão concorrente.
2. **Sprint 2.** Entregue resultado com lacunas legíveis, origem e versão. Separe histórico de indicação no pré-natal. Cubra caso inconclusivo, divergência DUM/ultrassom, alerta e indisponibilidade de IA.
3. **Sprint 3.** Entregue retomada por URL, melhorias da fila, edição cadastral e configuração OIDC por ambiente. Teste os dois perfis com API e banco locais, incluindo passagem de unidade e HTTP 403.
4. **Sprint 4.** Revise visual e acessibilidade com a equipe. Observe com dados sintéticos se a pessoa localiza o atendimento, identifica a paciente, registra a avaliação e aprova o SBAR sem precisar de orientação verbal.

Mantenha testes do modo demo para interação, testes HTTP para aderência ao contrato e pelo menos um roteiro com backend, PostgreSQL e OIDC reais antes de entregar a nova versão. Use o mesmo conjunto de cenários para comparar o demo e a API, especialmente encerramento, reenvio e aprovação.
