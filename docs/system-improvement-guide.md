# Guia de melhorias e próximas funcionalidades

O Gestacolhe começou pelo atendimento virtual a gestantes. A base atual inclui fila de urgência por unidade, videochamada, retomada de consultas em andamento, registro clínico com revisão profissional, histórico para paciente e médico e receitas com vários medicamentos emitidas pelo backend. Este guia propõe uma ordem de implementação e critérios de entrega para evoluir essa base.

## 1. Consolidar o teleatendimento

| Melhoria | Implementação proposta | Critério de entrega |
|---|---|---|
| Recuperação da fila e da sala | Reconciliar o estado persistido com o provedor de vídeo. Definir como recuperar reservas abandonadas e como tratar o retorno tardio de um evento. | Testes reproduzem reconexão, disputa entre médicos, indisponibilidade do provedor e sala encerrada remotamente. Uma solicitação em espera é visível para um médico elegível da unidade ou recebe um estado que permite nova solicitação. |
| Finalização e revisão | Testar o fluxo da videochamada até o fechamento clínico, incluindo recarregamento durante a revisão e repetição da requisição de finalização. | Enquanto a revisão está aberta, a prescrição continua editável. Após a finalização, a paciente vê **Consulta finalizada** e encontra os documentos emitidos no histórico. |
| Operação e suporte | Medir tempo de espera, reservas expiradas, falhas de entrada no vídeo e erros de PDF. Correlacionar falhas por identificador técnico. | A equipe consegue distinguir falhas da fila, da sala e da geração de PDF pelos indicadores. Logs e métricas excluem conteúdo clínico e identificadores pessoais. |
| Acesso e privacidade | Revisar isolamento por unidade e titularidade em histórico, status de sala e downloads. Validar auditoria, retenção, acesso administrativo e restauração de backup com a instituição. | Testes exercitam acessos cruzados entre pacientes, profissionais e unidades. Um ambiente de teste recupera registros e documentos a partir de backup. |

## 2. Ampliar os documentos clínicos

1. **Pedidos de exame.** Começar por um pedido com um ou mais itens, observações do profissional, modelo próprio e acesso pela aba de documentos e pelo histórico da paciente.
2. **Atestados e declarações.** Criar modelos próprios com campos obrigatórios por tipo. Validar conteúdo, assinatura e verificação de autenticidade com a instituição antes da disponibilização.
3. **Ciclo de emissão.** Reaproveitar o vínculo com a consulta e o fluxo de rascunho, revisão, emissão e download. Definir versionamento, cancelamento e substituição. Preservar os dados da emissão para que mudanças posteriores de cadastro ou modelo mantenham a reprodução do documento.
4. **Catálogo de medicamentos.** Definir fonte, responsável e rotina de atualização. Registrar a versão da referência e preservar os dados usados nas receitas antigas quando itens forem corrigidos ou desativados.

A primeira entrega deve incluir testes de autorização, migração dos registros existentes, paginação da lista de documentos e geração de PDF no servidor. A paciente deve ver o tipo, a data de emissão e a unidade antes de baixar o arquivo. O rascunho fica disponível para a equipe autorizada até a emissão.

## 3. Evoluir o acompanhamento da gestação

| Próxima funcionalidade | Primeira entrega verificável |
|---|---|
| Agenda de consultas | Criar horários por unidade, oferecer agendamento e permitir cancelamento e reagendamento. Testar concorrência por horário e manter o acesso à fila de urgência. |
| Linha do tempo da gestação | Reunir consultas, documentos e marcos do pré-natal por gestação. Testar a distinção entre gestações da mesma paciente e preservar a autoria dos registros. |
| Retorno e notificações | Registrar plano de retorno e comunicar disponibilidade de documentos no portal. Para canais externos, validar consentimento e envio de mensagens sem conteúdo clínico. |
| Integração com prontuário | Selecionar sistemas prioritários e definir identidade, mapeamento, rastreabilidade e recuperação de falhas antes de trocar dados reais. |

## 4. Validar a assistência por IA

- Manter o laudo sugerido como rascunho. Registrar autor, versão, edição e aprovação humana. A emissão de documentos e o fechamento da consulta continuam sendo ações explícitas do profissional.
- Avaliar a ferramenta de elaboração de laudo com casos sintéticos conhecidos, incluindo histórico ausente, informações contraditórias, falha do provedor e instruções inseridas em texto livre. Medir afirmações sem respaldo, dados omitidos e alterações feitas durante a revisão.
- Registrar a versão das instruções e do modelo junto à execução e limitar seu acesso ao contexto autorizado da consulta. Revisar o fluxo e o uso de dados com a instituição antes de ampliar o acesso.

Para cada entrega, registre o contrato da API, as mudanças no portal, o plano de migração e os cenários de teste. Use perfis sintéticos distintos de paciente, profissional e administrador nos testes de ponta a ponta. Os guias de execução e integração ficam no [README do backend](../README.md) e no [guia de teleatendimento](telecare.md).
