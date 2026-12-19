# Football Studio Analyzer — Android MVP

Aplicativo Android nativo em Kotlin com painel escuro, histórico local, percentuais CASA–EMPATE–VISITANTE, sequência atual, inserção manual e leitor experimental de tela com OCR (ML Kit).

## Compilar pelo celular
O workflow em `.github/workflows/android-apk.yml` compila o APK de depuração na nuvem. Abra a aba **Actions**, selecione **Gerar APK Android** e execute **Run workflow**. Ao terminar, baixe o artifact `FootballStudioAnalyzer-debug-apk`, extraia o ZIP e instale `app-debug.apk`.

## Limitações
O OCR é experimental e só reconhece textos explícitos como “RESULTADO: CASA”, “HOME WINS” ou “DRAW”. O layout do jogo pode não expor um texto inequívoco; confirme os resultados e use o registro manual quando necessário. As estatísticas descrevem frequências passadas e não preveem resultados futuros.