# Assets esperados

Coloca aquí los archivos gráficos y de audio. El código base funciona sin ellos
(dibuja un personaje provisional), pero con assets se ve el personaje real.

## sprites/

| Archivo | Uso | Tamaño sugerido |
|---|---|---|
| `idle.png` | Sprite principal (se usa hoy en el código) | 68x68 px o más, con canal alfa |
| `walk_1.png` ... `walk_4.png` | Ciclo de caminata (pendiente de implementar) | igual que idle |
| `drag.png` | Pose cuando lo agarras (pendiente) | igual que idle |
| `fall.png` | Pose cayendo (pendiente) | igual que idle |

Requisitos de estilo: fondo transparente (PNG con alfa), vista lateral o 3/4,
mismo tamaño de canvas en todos los frames.

## sounds/

| Archivo | Uso |
|---|---|
| `land.wav` | Impacto contra el suelo |
| `grab.wav` | Al agarrar |
| `throw.wav` | Al soltar con velocidad |
