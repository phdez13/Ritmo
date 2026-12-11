# Preparar Ritmo para Google Play

## Antes de crear la app en Play Console

- El identificador de paquete preparado para Ritmo es `com.ritmo.app`. Comprueba en Play Console que esté disponible antes de crear la ficha; Google Play fija el identificador al primer envío.
- Decide el nombre de desarrollador y un correo público de contacto. Estos datos se necesitan para el perfil y la política de privacidad.
- La app usa almacenamiento local y no integra servidor, analítica ni anuncios. Revisa de nuevo los permisos y las etiquetas de seguridad de datos cada vez que se añada una dependencia o una función conectada.
- La política de privacidad está en `PRIVACIDAD.md`. Reemplaza los datos de contacto pendientes y publícala en una URL HTTPS, accesible sin cuenta y en formato de página web. Google Play exige una política enlazada en la ficha y dentro de la app.

## Distribución de prueba

1. Crea y verifica la cuenta de Play Console.
2. Crea la ficha de Ritmo con el identificador de paquete elegido y acepta Play App Signing.
3. Completa la ficha, clasificación por edades, declaraciones de contenido y Data safety.
4. Genera un AAB firmado con la clave de subida y súbelo a **Internal testing**. Añade tu cuenta Google como tester y comparte el enlace de participación.
5. Para cada actualización, aumenta `versionCode` y ajusta `versionName`, genera un AAB y súbelo a la misma pista. Play distribuye las actualizaciones a través de Play Store.

La tarea `:app:assembleDebug` crea una APK de desarrollo para instalación directa. La tarea `:app:bundleRelease` genera el AAB de publicación y falla con un mensaje claro si no se ha configurado la clave de subida.

## Proteger la clave de subida

No guardes la clave ni sus contraseñas en GitHub ni en el repositorio. Genera la clave de subida fuera del proyecto y añade sus valores únicamente a `~/.gradle/gradle.properties`:

```properties
ritmoUploadStoreFile=/ruta/privada/ritmo-upload.jks
ritmoUploadStorePassword=CAMBIAR
ritmoUploadKeyAlias=ritmo-upload
ritmoUploadKeyPassword=CAMBIAR
```

Mantén una copia segura de la clave y las contraseñas. Play App Signing conserva la clave que firma las instalaciones; esta clave local es la que autentica los AAB que se suben.

## Valores de compilación actuales

- `applicationId`: `com.ritmo.app` (verificar disponibilidad en Play Console antes de crear la ficha)
- `versionName`: `1.1.0`
- `versionCode`: `2`
- `compileSdk` / `targetSdk`: `36`
- `minSdk`: `26`

El proyecto usa Android Gradle Plugin 8.11.1, que admite compilar con API 36. La compilación de CI está en `.github/workflows/android.yml`; compila la APK debug en cada push a `main` y en cada pull request. La publicación del AAB sigue siendo manual para mantener las claves fuera del CI hasta que se configure expresamente.

## Migración desde la APK anterior

La APK que ya está instalada usa otro identificador (`com.example.menusemanal`). La versión preparada para Play usa `com.ritmo.app`, así que Android la tratará como una app distinta y no migrará automáticamente los planes guardados localmente. Antes de instalar esta versión o distribuirla a testers, exporta y conserva los planes importantes; la app todavía no tiene una función propia de exportación/restauración completa.
