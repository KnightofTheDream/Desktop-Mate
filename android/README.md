# VRMA Converter Android

Aplicación Android que selecciona un video local, detecta la pose de una persona con ML Kit y exporta una animación VRM Animation (`.vrma`).

## Compilación

Requiere JDK 17 y Android SDK 35.

```bash
cd android
./gradlew assembleDebug
```

La APK de debug queda en:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

## Pruebas

```bash
cd android
./gradlew testDebugUnitTest
```

## Uso

1. Instala `app-debug.apk` en un dispositivo Android 6.0 o superior.
2. Pulsa **Seleccionar video** y elige un video.
3. Elige la ubicación y el nombre del archivo `.vrma` de destino.
4. Espera a que termine el procesamiento y abre el archivo con una aplicación compatible con VRM Animation.

## Limitaciones

- La conversión es aproximada: parte de landmarks 2D y no recupera profundidad ni calibración de cámara.
- Funciona mejor con persona de cuerpo completo visible, buena iluminación y poco solapamiento.
- Se hace un muestreo a 15 FPS y se limita a 900 frames por conversión.
- El video se procesa en el dispositivo; no se sube a ningún servidor.
- El archivo `.vrma` contiene animación humanoide, no el modelo VRM ni el video original.
