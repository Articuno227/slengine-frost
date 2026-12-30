# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · [DE](README.de.md) · [PL](README.pl.md) · **ES** · [FR](README.fr.md) · [PT](README.pt.md) · [TR](README.tr.md) · [JA](README.ja.md) · [ZH](README.zh.md)

Fork independiente para Android, destinado a drafts de partidas clasificatorias de Brawl Stars (Android 8+).

## Funciones

Recomendaciones para ti y tus compañeros, sugerencias de composición de equipo, superposición Frost y Material You. Live requiere permisos de captura de pantalla y superposición; todas las decisiones de juego son manuales.

## Capturas de pantalla

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.4 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.4 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.4 — settings"></a>
</p>

*Pantallas reales de Slengine Frost 1.4 con datos de demostración.*

## Estado

**1.4:** versión candidata de prueba privada, no definitiva. Aún no hay APK público. Slesta concedió permiso escrito para publicar el 30 de diciembre de 2026, sujeto a sus condiciones. La publicación exige superar las pruebas, que el propietario verifique en un teléfono real la instalación, actualización, superposición y un draft completo, y apruebe ese APK exacto. [CI ✓](https://github.com/Articuno227/slengine-frost/actions/runs/52762248714).

## Condiciones

Solo la API GET y la caché existentes; sin consultas periódicas adicionales, peticiones masivas ni en segundo plano. Detenerse ante 429; pausa de cinco minutos ante 503. Sin anuncios, pagos, funciones de pago ni donaciones a cambio de ventajas. Sin nuevo seguimiento ni subida de capturas.

Los drafts activos siguen usando GET al servidor. Las respuestas exitosas idénticas se reutilizan en memoria durante un máximo de cinco minutos (32 entradas; sin persistencia). El perfil guardado y los recursos de reconocimiento incluidos o almacenados en caché se guardan en el dispositivo. La actualización manual sustituye las consultas automáticas tras la partida y la actualización de datos en segundo plano; el Elo exacto de la sala no está disponible automáticamente por ahora. Sin bucle de actualización automática.

## Créditos y soporte

Fork no oficial de [Slengine de Slesta](https://github.com/Slesta21/slengine-ios). API de Slengine de [slesdrafts.com](https://slesdrafts.com).

Slengine Frost es obra de **Articuno227**. [Informa de errores de Frost aquí](https://github.com/Articuno227/slengine-frost/issues), no en Slengine.

[Licencia](../../LICENSE) · Desarrollo asistido por IA: Dottie (ChatGPT, OpenAI). Proyecto de fans no oficial; sin respaldo de Supercell.
