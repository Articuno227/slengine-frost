# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · Español · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md) · [Türkçe](README.tr.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

Fork independiente y no oficial de [Slengine](https://github.com/Slesta21/slengine-ios) para los drafts competitivos de Brawl Stars en Android.

## Funciones
- Plan temprano de tres brawlers y hasta dos alternativas compatibles por puesto; sugerencias separadas para ti y tus compañeros.
- Overlay Frost compacto de dos columnas, controles Material You, reconocimiento de cartas en movimiento y configuración recuperable de permisos.
- Preparación final con probabilidad de victoria y consejos de objetivo, evitar y apoyar para los tres aliados; Frost al 90 % por defecto, transparencia del 40 % corregida y minimización única opcional.
- Compresión sin pérdidas de datos de partidas clasificatorias, reconocimiento optimizado y CI más rápido.
- Notas manuales de partidas y métricas agregadas de rendimiento opcionales: solo locales, desactivadas por defecto y con consentimiento explícito.

## Estado
**[1.9 — última versión pública](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1.102 pruebas automatizadas superadas (4 omisiones existentes); falta verificar 1.9 en un teléfono real.

**1.9:** Copia y restauración manual, minimización única tras la cuenta atrás (activada por defecto), sugerencias locales opcionales del resultado con confirmación y recomendaciones de mapa provisionales cuando no se conocen los rivales. No se modelan los modificadores del evento.

[Código fuente 1.9](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## Vista previa
Pantallas de demostración sintéticas generadas por el CI de la versión 1.9, no partidas reales.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Uso y privacidad
Android 8+. Live requiere captura de pantalla y permiso de superposición. Los jugadores deciden manualmente. Las solicitudes GET de draft idénticas y exitosas se reutilizan hasta cinco minutos; las cachés de perfil y reconocimiento son locales. Actualización manual; sin sondeos adicionales, subida de capturas ni registro automático de resultados.

## Créditos
Fork no oficial de [Slengine de Slesta](https://github.com/Slesta21/slengine-ios). API de Slengine por [slesdrafts.com](https://slesdrafts.com).
Propietario: **Articuno227** · Desarrollo asistido por IA: **Dottie y Astra (ChatGPT, by OpenAI)**.
[Licencia](LICENSE): publicación autorizada por escrito por Slesta, sujeta a sus condiciones. Reporta errores de Frost en [nuestro repositorio](https://github.com/Articuno227/slengine-frost/issues), no en Slengine. Proyecto no oficial de fans, sin respaldo de Supercell.

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
