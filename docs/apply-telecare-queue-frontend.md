# Aplicar a correção da fila de teleatendimento

O portal já tem telas de teleatendimento para médico e paciente. Esta correção acrescenta à tela **Fila** um painel de vídeo com contagem própria, atualização e um atalho para abrir ou retomar a consulta. Ela também distingue uma falha na leitura da fila de uma fila realmente vazia.

## Onde aplicar

- Repositório Angular: `/home/igorbavand/Documents/projects/gestacolhe-portal/gestacolhe-portal`
- Patch: [telecare-queue-portal.patch](telecare-queue-portal.patch)
- Base de referência: commit `9d67244` do portal, que já inclui a sala de vídeo com registro clínico integrado.

Em um terminal ou sessão do Codex com permissão de escrita no frontend, execute:

```bash
cd /home/igorbavand/Documents/projects/gestacolhe-portal/gestacolhe-portal
git status --short
git apply --check /home/igorbavand/Documents/projects/gestacolhe/docs/telecare-queue-portal.patch
git apply /home/igorbavand/Documents/projects/gestacolhe/docs/telecare-queue-portal.patch
git diff --check
git status --short
```

Se `git apply --check` apontar divergências, reconcilie só os trechos afetados e preserve as alterações locais. Se suspeitar que o patch já foi aplicado, confira com `git apply --reverse --check` usando o mesmo caminho. A alteração usa as dependências já instaladas no portal.

## Contrato e arquivos alterados

| Parte do portal | Comportamento esperado |
|---|---|
| `src/app/features/queue/queue.ts` e `queue.html` | Mantêm a fila geral em `GET /api/v1/units/{unitId}/encounters` e exibem a contagem de vídeo de `GET /api/v1/units/{unitId}/telecare/physician/queue`. O painel de vídeo aparece quando `GET /api/v1/me` informa `canProvideTelecare: true` na unidade ativa. |
| `src/app/features/telecare/telecare.ts` e `telecare.html` | Consultam separadamente a contagem e a consulta ativa, identificam a unidade e mostram falhas com ação de atualização. |
| `src/app/features/queue/queue.spec.ts` | Cobre fila geral vazia com pacientes na fila de vídeo, indisponibilidade da fila de vídeo e ausência de permissão médica. |

O endpoint médico da fila devolve `{"waiting":2}`, por exemplo. A lista geral pode devolver `[]` na mesma unidade. Depois de **Atender por vídeo**, o backend reserva a próxima paciente e a retira da contagem em espera. Use `GET .../telecare/physician/active` para identificar a consulta médica atual.

## Verificar no ambiente local

1. Inicie o backend, o PostgreSQL e o Keycloak. Use a mesma unidade nos dois perfis do navegador.
2. Entre no portal como paciente sintética, selecione **Aurora** e clique em **Entrar na fila**. Confirme a mensagem **Você está na fila**.
3. Em outra sessão, entre como médico de Aurora e abra **Fila**. Confirme que **Fila de teleatendimento** mostra pelo menos uma paciente em espera, mesmo que **Fila geral da unidade** esteja vazia.
4. Clique em **Abrir teleatendimento → Atender por vídeo**. A paciente deve deixar a contagem de espera e ver o estado de preparação ou sala disponível. A criação da sala depende das credenciais Twilio configuradas no backend.
5. Na aba **Network** do navegador, verifique a unidade na URL e o retorno de `/telecare/physician/queue`. Se a chamada falhar, a tela deve informar erro e permitir atualização. Uma conta sem permissão médica deve ficar sem o painel.

Para compilar e executar o teste novo:

```bash
npx ngc -p tsconfig.app.json --noEmit
npx ngc -p tsconfig.spec.json --noEmit
npm test -- --watch=false --browsers=ChromeHeadless --include=src/app/features/queue/queue.spec.ts
```

O patch passou na verificação de aplicação e na compilação Angular do código e dos testes em uma cópia do portal. A execução dos testes no navegador ficou pendente porque a sessão bloqueou a porta do Karma.
