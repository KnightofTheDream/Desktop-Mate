# VRMA Converter Android

Aplicación Android que selecciona un video local, detecta la pose de una persona con ML Kit y exporta una animación VRM Animation (`.vrma`). El resultado se reproduce sobre `model1.2.vrm` usando Three.js dentro de un WebView.

## Requisitos

- JDK 17 y Android SDK 35 para compilar la app.
- Node.js 20 o superior solo para regenerar el bundle del visor.
- Dispositivo Android con arquitectura `arm64-v8a`.

## Compilación

```bash
cd android
./gradlew assembleDebug
```

La tarea `copyVrmModel` copia `model1.2.vrm` desde la raíz del repositorio durante el build. La APK de debug queda en:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

## Regenerar el visor

El bundle ya está incluido en `app/src/main/assets/viewer/viewer.js`. Para regenerarlo después de cambiar `viewer/src/main.js`:

```bash
cd android/viewer
npm ci
npm run build
```

## Pruebas

```bash
cd android
./gradlew testDebugUnitTest lintDebug
```

## Uso

1. Instala `app-debug.apk` en un dispositivo compatible.
2. Selecciona el ángulo: **Frente**, **Perfil →** o **De espaldas**.
3. Pulsa **Seleccionar video** y elige un video.
4. Observa el progreso por frames. Si la detección lleva 30 segundos sin avanzar, la app muestra un aviso para revisar el video.
5. Espera a que el modelo `model1.2.vrm` reproduzca la animación.
6. Usa **Guardar .vrma** para elegir el archivo de destino o **Compartir .vrma** para enviarlo a otra app.

## Limitaciones

- La conversión es aproximada: parte de landmarks 2D y no recupera profundidad ni calibración de cámara.
- **Perfil →** asume que la persona mira hacia la derecha; **De espaldas** invierte horizontalmente los landmarks.
- Funciona mejor con persona de cuerpo completo visible, buena iluminación y poco solapamiento.
- Se hace un muestreo a 15 FPS y se limita a 900 frames por conversión.
- El video se procesa en el dispositivo; no se sube a ningún servidor.
- El archivo `.vrma` contiene animación humanoide, no el modelo VRM ni el video original.
- La APK actual incluye solo la arquitectura `arm64-v8a` para mantener un tamaño de descarga manejable.
