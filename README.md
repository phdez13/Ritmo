# Ritmo · Menú y entrenamiento para Android

Aplicación Android nativa para planificar comidas y entrenamientos con fechas de calendario, importar menús desde PDF, Markdown o JSON, y añadir dos widgets independientes a la pantalla de inicio.

## Abrir y ejecutar

1. Abre esta carpeta en Android Studio (versión reciente, con JDK 17).
2. Deja que Gradle sincronice el proyecto.
3. Conecta el Galaxy S26 Plus con la depuración USB activada o inicia un emulador y pulsa **Run**.
4. En el teléfono, mantén pulsada la pantalla de inicio, abre **Widgets** y coloca **Ritmo · Comidas** o **Ritmo · Entrenamientos**. Puedes usar uno o los dos.

Para generar una APK de prueba desde un equipo con JDK 17 y Android SDK Platform 36, ejecuta `./gradlew :app:assembleDebug`. La salida queda en `app/build/outputs/apk/debug/app-debug.apk`. Los APK generados no se incluyen en Git.

La preparación para Google Play está en [PUBLISHING.md](PUBLISHING.md): incluye configuración del AAB firmado, pruebas internas y versiones. La política de privacidad todavía requiere datos de contacto del desarrollador antes de publicarse; consulta [PRIVACIDAD.md](PRIVACIDAD.md).

## Uso

- Pulsa el botón flotante **+** para añadir una comida a mano, importar un PDF o pegar un menú. Para corregir una comida, toca su tarjeta o **Editar**; el momento aparece una vez y el título no repite la categoría.
- El icono de menú en la barra superior abre **Ajustes** desde una pantalla propia, para que las preferencias no tapen la semana mientras la consultas.
- En **Pegar menú**, puedes escribir o pegar el contenido y descargar la plantilla Markdown desde el mismo editor.
- Las calorías son opcionales. En el PDF de ejemplo se conservan las cifras orientativas impresas por ingesta; la app no recalcula ni valida valores nutricionales.
- En una tarjeta, **Editar** abre sus datos para corregirlos; al tocar una comida desde el widget puedes consultar detalles y eliminarla.
- La pantalla principal muestra los días consecutivos desde hoy, con el selector fijado arriba, continuidad al desplazarse, fechas con contenido destacadas y carga progresiva. Usa **Calendario completo** para consultar fechas anteriores; cada fecha conserva lo que estaba planificado, sin registrar si se consumió.
- El widget empieza en la siguiente comida planificada. Desliza verticalmente para consultar comidas anteriores o posteriores; las comidas sin plan y los tipos ocultos en Ajustes no aparecen. Toca una comida para abrir su fecha y detalle.
- En **Ajustes** puedes personalizar los horarios sugeridos de desayuno, media mañana, comida, merienda y cena; ocultar tipos de comida del widget; mostrar u ocultar kcal; y cambiar el nombre de la ración.
- Los recordatorios están apagados inicialmente. Si los activas, Ritmo programa un aviso con el plato y su hora. Android puede retrasar avisos durante el ahorro de batería; la app no solicita permiso de alarmas exactas.
- En **Plantilla Markdown** puedes guardar un `.md` desde el selector de archivos del sistema y completarlo. Si el contenido importado incluye `Semana del: AAAA-MM-DD` o `DD/MM/AAAA`, la app asigna esa semana; si falta la fecha, te pide elegirla. `Ración: ...` se guarda como nombre de ración.
- **Importar PDF** abre el selector de archivos, extrae el texto y muestra un borrador editable. Reconoce días, nombres habituales de ingestas y horas en formatos variados; conserva cantidades y kcal que pueda identificar. Si no puede separar el contenido con seguridad, muestra el texto extraído para corregirlo o copiarlo y pedir a ChatGPT que lo transforme a la plantilla Markdown de abajo. La app no envía el PDF a ChatGPT. Un PDF escaneado como imagen necesitará OCR.
- Revisa el borrador del PDF antes de importarlo: al extraer texto, las tablas y columnas pueden cambiar de orden. Si encuentra **Tu ración**, intenta conservarla y omitir la columna de Paula.
- Usa la navegación inferior para alternar entre **Menú** y **Entrenamientos**. Ambos apartados muestran los próximos siete días, permiten consultar meses anteriores y usan el mismo calendario por fecha.
- En **Entrenamientos**, toca una tarjeta para editarla o usa el botón flotante **+** para añadir una sesión, pegar Markdown/JSON o extraer texto de un PDF. El widget se sitúa en la próxima sesión y permite desplazarse por sesiones anteriores y posteriores; la categoría se muestra una sola vez y los ejercicios largos quedan disponibles al desplazarse.
- Los planes de entrenamiento importados se repiten semanalmente desde la fecha elegida hasta que importes otro plan. Las ediciones manuales son excepciones para la fecha seleccionada; las versiones anteriores permanecen en el historial.
- Si una sesión tiene una hora, puedes activar en **Ajustes** un recordatorio opcional para la próxima sesión con hora. Las sesiones sin hora no generan avisos.
- Los datos se guardan en el almacenamiento privado de la app en ese teléfono.

## Importar una semana desde ChatGPT

En la app, pulsa **Pegar menú** y pega JSON o Markdown. El Markdown está pensado para que ChatGPT lo produzca y para que puedas corregir el borrador extraído de un PDF. La importación valida el contenido y pide confirmación antes de reemplazar el menú existente.

Formato Markdown recomendado:

```markdown
# Menú semanal
Semana del: 2026-12-14
Ración: Pablo

## Lunes
### 08:00 | Desayuno
- Plato: Yogur con avena y fruta
- Cantidades: yogur 200 g; avena 50 g; manzana 150 g
- Calorías: 450 kcal

### 14:00 | Comida
- Plato: Pollo con arroz
- Cantidades: pollo 150 g; arroz 80 g en seco; verduras 150 g
- Calorías: 620 kcal
```

Petición sugerida para ChatGPT: «Genera mi menú de lunes a domingo en Markdown y sigue exactamente esta estructura: `## Día`, `### Ingesta` (o `### HH:mm | Ingesta` si quiero fijar la hora), `- Plato: ...`, `- Cantidades: ...`, `- Calorías: ... kcal`. Una sección por comida, cantidades por ración y calorías por ración. Omite campos desconocidos en vez de inventarlos. No añadas texto fuera del Markdown».

La app usa el tema Material 3 con una paleta propia en tonos melocotón y verde, formas redondeadas, icono adaptativo a juego y versión monocroma para iconos temáticos.

Formato esperado:

```json
{
  "semana": [
    {
      "dia": "Lunes",
      "comidas": [
        {
          "hora": "14:00",
          "plato": "Bowl de pollo y arroz",
          "ingredientes": ["Arroz: 80 g en seco", "Pollo: 150 g", "Verduras: 120 g"],
          "calorias_kcal": 560
        },
        {
          "hora": "21:00",
          "plato": "Tortilla con ensalada",
          "ingredientes": ["Huevos: 2 unidades", "Patata: 180 g", "Ensalada: 100 g"],
          "calorias_kcal": 430
        }
      ]
    },
    {
      "dia": "Martes",
      "comidas": [
        {
          "hora": "14:00",
          "plato": "Lentejas con verduras",
          "ingredientes": ["Lentejas: 80 g en seco", "Zanahoria: 60 g", "Cebolla: 40 g"],
          "calorias_kcal": 490
        }
      ]
    }
  ]
}
```

Petición sugerida para ChatGPT: «Prepara mi dieta de lunes a domingo y devuélvela únicamente como JSON válido con la estructura del ejemplo: `semana` contiene objetos con `dia` y `comidas`; cada comida tiene `hora` en formato HH:mm, `plato`, `ingredientes` como lista de cantidades y unidades, y `calorias_kcal` como número entero por ración. No incluyas texto fuera del JSON».

## Importar entrenamiento

En **Entrenamientos**, puedes añadir sesiones a mano o importar Markdown, JSON o texto extraído de un PDF. El texto PDF queda como borrador para revisar y convertir a la estructura de abajo. Cada semana importada se repite desde la fecha indicada; las ediciones manuales solo cambian la fecha seleccionada.

Formato Markdown recomendado:

```markdown
# Entrenamiento semanal
Semana del: 2026-12-14

## Lunes
### Gimnasio | Fuerza de tren inferior
- Sentadilla: 4 × 8
- Peso muerto rumano: 3 × 10

## Miércoles
### 18:30 | Carrera | Rodaje suave
- 35 minutos a ritmo cómodo
```

Pídele a ChatGPT: «Devuelve mis entrenamientos en Markdown con `## Día`, `### Tipo | Nombre de sesión` o `### HH:mm | Tipo | Nombre de sesión` si indico una hora, y cada ejercicio como una viñeta. Una sesión por encabezado; no inventes horas y no añadas texto fuera del Markdown».

También se admite JSON con esta forma:

```json
{
  "entrenamiento": [
    {
      "dia": "Lunes",
      "tipo": "Gimnasio",
      "titulo": "Fuerza · tren inferior",
      "hora": "18:30",
      "ejercicios": [
        "Sentadilla: 4 × 8",
        "Peso muerto rumano: 3 × 10",
        "Prensa: 3 × 12"
      ]
    },
    {
      "dia": "Miércoles",
      "tipo": "Carrera",
      "titulo": "Rodaje suave",
      "ejercicios": ["35 minutos a ritmo cómodo"]
    }
  ]
}
```

Petición alternativa: «Organiza mis entrenamientos de la semana y devuélvelos únicamente como JSON válido con una lista `entrenamiento`; cada sesión lleva `dia`, `tipo`, `titulo`, `hora` opcional en formato HH:mm y `ejercicios` como lista de texto. No inventes horas ni añadas explicaciones fuera del JSON».

## Estructura

- `app/src/main/java/.../MainActivity.kt`: pantalla semanal, entrada y detalle de comidas.
- `app/src/main/java/.../MenuData.kt`: almacenamiento local y selección de la siguiente comida.
- `app/src/main/java/.../MenuWidget.kt`: actualización del widget Android.
