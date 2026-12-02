# Sala de teleatendimento do Gestacolhe

O teleatendimento tem uma fila por unidade. A paciente autenticada entra na fila. O médico chama a próxima paciente elegível, abre a sala e cada pessoa entra com seu próprio token Twilio. O backend cria um atendimento clínico vinculado assim que a sala fica disponível. A sala usa Twilio Programmable Video com capacidade de duas pessoas e criação sem gravação ou transcrição automática. A Twilio recebe identificadores técnicos, sem nome ou prontuário. [API de salas da Twilio](https://www.twilio.com/docs/video/api/rooms-resource)

## Configuração

- Configure `TWILIO_ACCOUNT_SID`, `TWILIO_API_KEY_SID` e `TWILIO_API_KEY_SECRET` no backend. Use uma chave de API Twilio Video da região US1. Mantenha o segredo fora do navegador e do Git. [Tokens de acesso Twilio Video](https://www.twilio.com/docs/video/tutorials/user-identity-access-tokens)
- Inicie o backend com PostgreSQL para aplicar a migração `V2__teleconsultations.sql`. Use contas OIDC sintéticas distintas para administração, médico e paciente, com tokens de acesso destinados à audiência do backend.
- Cadastre o médico na unidade via gestão de profissionais, com conselho `CRM`, número e UF. Após a conferência administrativa, ative o vínculo `CLINICIAN`. O backend exige vínculo ativo e cadastro com CRM para acessar a fila médica. O campo `canProvideTelecare` de `GET /api/v1/me` indica essa capacidade por unidade.
- Cadastre a paciente na unidade. Como administrador, vincule o `sub` verificado da conta OIDC ao cadastro com `PUT /api/v1/units/{unitId}/patients/{patientId}/telecare-identity` e corpo `{"subject":"<sub da conta da paciente>"}`. O vínculo é idempotente para a mesma conta. Uma troca de titularidade exige um fluxo administrativo separado.

## Aplicar o portal Angular

O patch aplica a interface ao repositório do portal. Ele inclui **Entrar como paciente**, fila da paciente, menu **Teleatendimento** para médicos, controles de câmera e microfone, reconexão e encaminhamento ao registro clínico.

Na raiz do portal:

```bash
git apply --check /home/igorbavand/Documents/projects/gestacolhe/docs/telecare-portal.patch
git apply /home/igorbavand/Documents/projects/gestacolhe/docs/telecare-portal.patch
npm install --save-exact twilio-video@2.32.1
npm install -D --save-exact @types/events@3.0.3
npm start
```

O patch parte do portal analisado neste projeto. Se o código tiver mudado desde então, reconcile os trechos indicados por `git apply --check`. Use HTTPS em um ambiente compartilhado. Para teste no próprio computador, use `localhost`, com câmera e microfone disponíveis no navegador. [SDK JavaScript da Twilio Video](https://www.twilio.com/docs/video/javascript-v2-getting-started)

## Roteiro com dois usuários

1. Em uma janela, entre como paciente e selecione **Entrar na fila**.
2. Em outro perfil do navegador, entre como médico na mesma unidade. Abra **Teleatendimento** e selecione **Chamar próximo**. Selecione **Abrir sala**.
3. Aguarde o estado **Sala disponível** nas duas janelas. Selecione **Entrar na videochamada** separadamente nas duas contas e conceda as permissões de mídia.
4. Teste microfone, câmera e saída individual do vídeo. A saída individual permite voltar enquanto a sala estiver disponível. O médico pode **Encerrar sala** para ambos e abrir o registro vinculado.
5. Tente obter o token com uma terceira conta, ou com a enfermagem sem CRM. A API deve negar o acesso. Em outra unidade, a paciente só enxerga vínculos próprios.

O navegador consulta periodicamente o estado. Uma falha na criação mantém a reserva e permite tentar novamente ou cancelar antes de abrir a sala. Uma falha no encerramento deixa a sala em `CLOSING` para o médico repetir a ação. A Twilio encerra salas vazias ou sem uso pelo timeout configurado. O estado local pode exigir encerramento explícito pelo médico caso a Twilio já tenha encerrado a sala. A saída individual do navegador desconecta a mídia e não encerra a consulta clínica.

## Contrato HTTP

Todos os endpoints exigem token OIDC. As rotas abreviadas usam o prefixo `/api/v1/units/{unitId}/telecare`. A descoberta de unidades da paciente usa `GET /api/v1/telecare/patient/units`.

| Ação | Rota |
|---|---|
| Entrar ou retomar a fila | `POST /patient/queue` |
| Descobrir consulta ativa e consultar estado | `GET /patient/active`, `GET /patient/{id}` |
| Sair enquanto aguarda | `POST /patient/{id}/cancel` |
| Consultar fila e consulta médica ativa | `GET /physician/queue`, `GET /physician/active` |
| Assumir o próximo atendimento | `POST /physician/claim-next` |
| Abrir ou retomar preparação da sala | `POST /physician/{id}/start` |
| Cancelar reserva sem sala liberada | `POST /physician/{id}/cancel` |
| Obter token exclusivo da sala | `POST /patient/{id}/video-token`, `POST /physician/{id}/video-token` |
| Encerrar a sala | `POST /physician/{id}/close` |

`active` e `claim-next` retornam HTTP 204 quando não há item aplicável. O token de vídeo só é emitido no estado `READY`, é restrito ao SID da sala e dura cinco minutos. `encounterId` é retornado na visão médica quando a sala fica pronta. O registro clínico segue o fluxo próprio de triagem, SBAR e encerramento.

Antes de usar com pacientes reais, valide o fluxo com a instituição e revise o tratamento de dados pela Twilio e as condições de operação clínica. O roteiro acima utiliza dados sintéticos.

## Diagnosticar HTTP 503 ao abrir a sala

A rota `/physician/{id}/start` devolve HTTP 503 quando o serviço de vídeo está indisponível. A consulta continua reservada e o médico pode tentar abrir a sala novamente. Confira a linha `Twilio Video` no console do backend logo após reproduzir:

| Log no backend | O que verificar |
|---|---|
| `configuration missing or invalid` | O log lista os nomes das variáveis inválidas. Confirme `TWILIO_ACCOUNT_SID` com prefixo `AC`, `TWILIO_API_KEY_SID` com prefixo `SK` e o segredo correspondente em `TWILIO_API_KEY_SECRET`. Reinicie pela mesma configuração do IntelliJ em que as variáveis foram cadastradas. |
| `upstream HTTP 401` ou `403` | Confira se a chave US1 e o segredo pertencem à mesma conta e se ela pode usar Programmable Video. O log inclui o código numérico da Twilio se ele estiver disponível. |
| `timed out` ou `could not open room` | Verifique se o ambiente em que o backend roda consegue alcançar `video.twilio.com` por HTTPS. |
| Outro `upstream HTTP` | Use o status e o código numérico para investigar a causa no console da Twilio. |

O log evita imprimir os valores das variáveis, o corpo da resposta do provedor e tokens. [API de salas da Twilio](https://www.twilio.com/docs/video/api/rooms-resource)
