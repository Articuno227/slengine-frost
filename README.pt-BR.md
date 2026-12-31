# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · Português (Brasil) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md) · [Türkçe](README.tr.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

Fork independente e não oficial do [Slengine](https://github.com/Slesta21/slengine-ios) para drafts ranqueados de Brawl Stars no Android.

## Recursos
- Plano antecipado de três brawlers com até duas alternativas compatíveis por posição; sugestões separadas para você e seus colegas.
- Overlay Frost compacto em duas colunas, controles Material You, reconhecimento de cartões em movimento e configuração recuperável de permissões.
- Preparação final com chance de vitória e dicas de alvo, evitar e apoiar para os três aliados; Frost com tamanho padrão de 90%, transparência de 40% corrigida e minimização única opcional.
- Compactação sem perdas dos dados ranqueados, reconhecimento otimizado e CI mais rápido.
- Anotações manuais de partidas e métricas agregadas de desempenho opcionais: somente locais, desativadas por padrão e com consentimento explícito.

## Status
**[1.9 — versão pública mais recente](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1.102 testes automatizados aprovados (4 ignorados já existentes); a verificação de 1.9 em um celular real ainda está pendente.

**1.9:** Backup e restauração manuais, minimização única após a contagem regressiva (ativada por padrão), sugestões locais opcionais de resultado com confirmação e recomendações provisórias de mapa quando os adversários são desconhecidos. Modificadores do evento não são modelados.

[Código-fonte 1.9](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## Prévia
Telas de demonstração sintéticas do CI da versão 1.9, não partidas reais.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Uso e privacidade
Android 8+. Live requer captura de tela e sobreposição. Os jogadores decidem manualmente. Requisições GET de draft idênticas e bem-sucedidas são reutilizadas por até cinco minutos; caches de perfil e reconhecimento ficam no dispositivo. Atualização manual; sem consultas adicionais, envio de capturas ou registro automático de resultados.

## Créditos
Fork não oficial do [Slengine de Slesta](https://github.com/Slesta21/slengine-ios). API do Slengine por [slesdrafts.com](https://slesdrafts.com).
Responsável pelo fork: **Articuno227** · Desenvolvimento assistido por IA: **Dottie e Astra (ChatGPT, by OpenAI)**.
[Licença](LICENSE): publicação autorizada por escrito por Slesta, sujeita às suas condições. Relate bugs do Frost em [nosso repositório](https://github.com/Articuno227/slengine-frost/issues), não no Slengine. Projeto de fãs não oficial, sem endosso da Supercell.

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
