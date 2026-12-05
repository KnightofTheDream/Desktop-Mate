# Desktop Mate

Mascota de escritorio (desktop pet) con físicas realistas: gravedad, rebotes,
fricción, y arrastre con el mouse para lanzarla por la pantalla.

## Estado actual (código base)

- Ventana sin bordes, siempre visible encima de todo (Windows) y con fondo
  transparente por color key (magenta).
- Física real con [Pymunk](https://www.pymunk.org/): cuerpo circular con masa,
  momento de inercia, gravedad, rebote (`elasticity`) y fricción contra el suelo.
- Arrastrar con el mouse: la mascota sigue el puntero con velocidad real, así que
  al soltarla sale lanzada con la inercia del movimiento.
- Aplastamiento contra bordes: si la arrastras hasta un borde se aplasta contra él
  (squash en el eje del impacto).
- Mover el área: si mantienes el empuje contra un borde (más de ~14 px más allá),
  el área completa sigue a tu cursor por la pantalla para reposicionarla; mientras
  se mueve, sus bordes se pintan de blanco para ver dónde la estás definiendo.
  Para soltar del borde sin soltar al personaje, arrastra de vuelta hacia dentro
  del área; al soltar el clic, el área queda donde la dejaste.
- Personaje provisional dibujado por código (con squash & stretch según
  velocidad, ojos que siguen el movimiento y parpadeo). Si colocas
  `assets/sprites/idle.png`, se usa ese sprite automáticamente.
- **Modelos VRM**: clic derecho sobre el personaje abre un menú con tres opciones:
  - **Escala (rueda)**: ajusta el tamaño con la rueda del ratón y fíjalo con un clic.
  - **Cargar personaje...**: abre el explorador para elegir tu modelo `.vrm`
    (VRoid, VRM 0.x). La malla se posiciona sobre el armazón humanoide del
    esqueleto (`VRM.humanoid.humanBones`): skinning correcto por skin, textura
    por píxel con UV de glTF, canal alfa por píxel (cabello y ropa con MASK),
    capa de decals para rasgos de la cara (ojos, pestañas, boca) y z-buffer.
    El armazón además posa los brazos hacia abajo (pose natural en vez de la
    T-pose de reposo) y encuadra el sprite en medio cuerpo (cabeza, cara y
    hombros), con los ojos dibujados sobre el flequillo para que la cara se
    vea a cualquier tamaño.
    Si el modelo no se puede mallar, se cae a un maniquí por piezas construido
    desde el esqueleto. Se recuerda en la configuración y se autocarga al
    arrancar.
  - **Mascota azul (inicio)**: vuelve al personaje redondo azul y a la escala
    inicial, y borra el modelo guardado.
- `R` reinicia la posición, `ESC` cierra.

## Requisitos

- Python 3.10+

```bash
pip install -r requirements.txt
python main.py
```

## Ejecutable (.exe)

El workflow `.github/workflows/build-exe.yml` compila `DesktopMate.exe` en un
runner de Windows con PyInstaller (spec en `desktop-mate.spec`) en cada push a
`main`, al crear un tag `v*` (también lo adjunta a la release) o manualmente
desde la pestaña Actions. Para compilar en local:

```bash
pip install -r requirements.txt pyinstaller
pyinstaller desktop-mate.spec
```

El resultado queda en `dist/DesktopMate.exe`.

## Estructura

```
main.py               Ventana, eventos, bucle principal
mate/world.py         Mundo físico (Pymunk): gravedad, suelo y paredes
mate/pet.py           La mascota: cuerpo físico, sprite y dibujo
mate/vrm.py           Carga y render de modelos VRM (glTF binario)
mate/armature.py      Armazón humanoide: maniquí por piezas desde el esqueleto
mate/push.py          Estado de empuje del área contra bordes
desktop-mate.spec     Configuración de PyInstaller para el .exe
assets/               Sprites y sonidos (ver assets/README.md)
releases/             .exe compilado por CI
```

## Materiales que faltan (pendientes)

1. **Sprites del personaje** — `assets/sprites/idle.png` (el resto de poses:
   caminar, agarrado, cayendo). Sin esto se ve el muñeco provisional.
2. **Sonidos** — `assets/sounds/land.wav`, `grab.wav`, `throw.wav`.
3. **Soporte macOS/Linux** — la transparencia y "always on top" solo está
   implementada para Windows; falta el equivalente por plataforma.
4. **Animaciones y estados** — máquina de estados (idle/caminar/caer/arrastre)
   conectada a la velocidad del cuerpo físico.
5. **Sonido de impacto** — conectar la colisión de Pymunk (`post_solve`) con el
   volumen según fuerza del golpe.
6. **Ícono y empaquetado** — ícono `.ico`, y ejecutable con PyInstaller.
7. **Comportamientos autónomos** — que camine solo, se aburra, o interactiones
   con bordes de pantalla reales (cruzar entre monitores).
