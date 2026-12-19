# Backend Cloudflare — Football Studio Analyzer

Este serviço faz a ponte entre o APK e a API terceirizada LynxMetrics. A chave LynxMetrics fica apenas como Secret no Cloudflare Worker; nunca deve ser adicionada ao GitHub nem ao APK.

## Rotas

- `GET /health` — verifica se o Worker está publicado.
- `GET /api/latest` — encaminha para o endpoint latest da LynxMetrics.
- `GET /api/results?limit=100` — encaminha o histórico (limite entre 1 e 100).

As duas rotas `/api/*` exigem `Authorization: Bearer <APP_ACCESS_TOKEN>`. A rota health não expõe credenciais.

## Configuração no Cloudflare

1. Crie uma conta em https://dash.cloudflare.com/ e confirme o e-mail.
2. Abra **Workers & Pages** e crie um Worker chamado `football-studio-proxy`.
3. No editor do Worker, publique o conteúdo de `src/index.js` (ou faça deploy pelo Wrangler).
4. Em **Settings → Variables and Secrets**, adicione como Secrets:
   - `LYNXMETRICS_API_KEY`: chave gerada no painel LynxMetrics para Football Studio.
   - `APP_ACCESS_TOKEN`: crie uma senha/token longo e aleatório, diferente da senha do Cloudflare.
5. Faça novo deploy após salvar os Secrets.
6. Teste `https://SEU-WORKER.workers.dev/health`. Deve responder com status ok.

**Nunca** envie esses valores pelo chat, coloque-os em commits, prints públicos ou no código do APK. O token usado pelo aplicativo também pode ser extraído de um APK; ele é uma barreira básica, não autenticação forte. Para distribuição pública, o ideal é autenticação individual e controles de abuso no servidor.

## Deploy pelo computador (alternativa)

Instale Node.js e Wrangler, depois execute nesta pasta:

```bash
npm install
npx wrangler login
npx wrangler secret put LYNXMETRICS_API_KEY
npx wrangler secret put APP_ACCESS_TOKEN
npm run deploy
```

O terminal pedirá os valores de forma interativa. Não os cole em comandos salvos ou no Git.

## Observações

- A LynxMetrics é um serviço de terceiros, não uma API oficial da BR365/Evolution.
- O Worker apenas repassa os dados; o formato exato da resposta precisa ser validado com a conta/API ativa antes de concluir a integração Android.
- Frequências e sequências históricas descrevem resultados passados e não preveem nem garantem a próxima rodada.
