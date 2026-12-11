## Menú de reacciones (0.2.4)

Entra al mundo y escribe **`/ec`** sin argumentos. Haz clic en un emoji para
mostrarlo sobre tu personaje; las flechas cambian de página si hay más de 45.
Los íconos son objetos de Minecraft: el PNG o GIF original aparece al reaccionar.
Solo verás las reacciones disponibles para tus permisos. El menú y
`/ec <nombre>` comparten el mismo tiempo de espera. No hace falta instalar un mod ni un pack.

Para dejar solo los comandos, agrega o cambia `reaction-menu-enabled: false` en
`plugins/EmojiCraft/config.yml` y ejecuta `/ec reload`. El menú viene activado
si no pones esa opción; puedes reactivarlo con `true`. No hace falta cambiar el JAR.

# EmojiCraft 0.2.2

**Estado: En pruebas.** Plugin de Winter’s Lab.

EmojiCraft muestra reacciones flotantes en Minecraft Java. El jugador usa `/emoji risa` y quienes estén cerca pueden verla durante tres segundos con la configuración inicial.

## Instalación

1. Usa **Paper para Minecraft Java 26.2 con Java 25**. Este JAR se compiló contra Paper API **26.2.build.135-stable**.
2. Compila el proyecto con las instrucciones de este README. Copia el archivo `target/EmojiCraft-Paper-26.2-0.2.2.jar` en `plugins/` y arranca Paper. El primer arranque crea `plugins/EmojiCraft/config.yml`, `emojis.yml` y trece imágenes de muestra.
3. Entra con Minecraft Java 26.2 y prueba `/emoji risa`. Para ver tu propia reacción, cambia a tercera persona.

El cliente puede usar Minecraft vanilla. El paquete solo contiene el plugin para Paper. Documentación de la API en [PaperMC](https://jd.papermc.io/paper/26.2/).

## Guía para jugadores

| Comando | Qué hace |
|---|---|
| `/emoji <nombre>` | Muestra una reacción sobre tu personaje. |
| `/emoji list` | Lista las reacciones que puedes usar. Al pasar el cursor sobre un nombre aparece su etiqueta. |
| `/emoji help` | Muestra los comandos disponibles. |
| `/emoji preview <nombre>` | Previsualiza una reacción visible solo para ti. Requiere permiso. |

Las diez muestras son `risa`, `amor`, `llorar`, `enojo`, `calavera`, `genial`, `ojos`, `aplauso`, `fiesta` e `interrogacion`. Usa Tab para completar nombres. Por defecto, puedes lanzar una reacción cada cinco segundos. El cooldown comienza cuando aparece el emoji y lo comparte con la vista previa.

## Guía para administradores

### Añadir un PNG o GIF

1. Guarda una imagen con fondo transparente como `gato.png` en `plugins/EmojiCraft/emojis/`. También puedes guardar `gato.gif`. Un icono centrado de 96 × 96 píxeles con contornos gruesos suele leerse bien en un mapa.
2. Ejecuta `/emoji reload` y espera la confirmación.
3. Ejecuta `/emoji gato` o búscalo con Tab.

El nombre deriva del archivo, se normaliza a minúsculas y usa entre 1 y 32 caracteres ASCII. Debe empezar por una letra o dígito y admite guiones y guiones bajos. Los nombres `help`, `list`, `preview` y `reload` están reservados. Si dos archivos producen el mismo nombre se descartan los dos, incluso si uno es PNG y el otro GIF. Para reemplazar una imagen, conserva su nombre de archivo y recarga. Para deshabilitarla, retira la imagen o establece `enabled: false`.

Opcionalmente, añade estas líneas bajo la clave `emojis:` del archivo `emojis.yml`:

```yaml
  gato:
    file: gato.png
    display-name: "Gato"
    permission: emojicraft.use.gato
    duration: 3
    enabled: true
    symbol: "★"
```

`file` es el nombre exacto dentro de `emojis/`. Cada comando registrado tiene sus propios permisos. Si varias reacciones apuntan al mismo PNG, configura todos los comandos que deban quedar restringidos. `symbol` es la representación en modo `text` y, al añadir un PNG nuevo sin símbolo, usa una estrella.

| Permiso | Predeterminado | Uso |
|---|---|---|
| `emojicraft.use` | Todos | Utilizar y listar los emojis permitidos. |
| `emojicraft.admin.preview` | Operadores | Vista previa privada, sujeta al permiso del emoji. |
| `emojicraft.admin.reload` | Operadores | Recargar desde disco. |
| El configurado en `permission` | Operadores salvo concesión explícita | Requisito adicional para ese emoji. |

### Ajustes globales

| Clave de `config.yml` | Valor inicial | Rango o efecto |
|---|---:|---|
| `mode` | `map` | PNG y GIF con mapas. `text` usa símbolos con TextDisplay. |
| `cooldown-seconds` | 5 | 0 a 300. Hay además una pausa mínima de 250 ms entre intentos de uso. |
| `default-duration-seconds` | 3 | 1 a `max-duration-seconds`. |
| `max-duration-seconds` | 10 | 1 a 60. |
| `view-distance` | 24 | 4 a 32 bloques. También aplica el seguimiento de entidades de Paper. |
| `max-emojis` | 64 | 1 a 128. Con límite lleno se cargan por orden de identificador. |
| `max-active` | 24 | 1 a 64 reacciones simultáneas en el servidor. |
| `max-png-bytes` | 1048576 | 128 a 2097152 bytes por imagen. |
| `max-png-dimension` | 512 | 16 a 1024 píxeles permitidos por lado. |
| `map-pool-limit` | 128 | 1 a 256 identificadores reservables. También limita el catálogo en modo mapa. |

El escaneo revisa hasta 1024 entradas y procesa hasta 256 imágenes distintas por carga. Las imágenes inválidas se registran en consola y se omiten. Un YAML inválido rechaza la recarga y conserva el catálogo activo. Una recarga válida cancela las reacciones activas, conserva los cooldowns y reutiliza los identificadores de mapas. Guarda `maps.dat` junto con el mundo original al hacer copias de seguridad. Los identificadores reservados pertenecen a EmojiCraft. Si faltan datos del mundo o el estado del pool es inválido, restaura una copia coherente o configura temporalmente `mode: text`.

### GIF de ejemplo

Usa `/ec preview corazon_latido`, `/ec preview calavera_rebote` o `/ec preview estrella_brillo` como operador. `/ec` y `/emojicraft` son alias de `/emoji`. Las muestras se copian una vez y se respetan los archivos que ya existan.

Cada GIF admite hasta 60 fotogramas y está sujeto a los límites de bytes y dimensiones de la configuración. El catálogo completo admite 600 fotogramas. La animación se repite mientras la reacción está visible, dura lo configurado para el emoji y comparte fase entre quienes muestran ese mismo emoji simultáneamente. Los fotogramas usan un mínimo de 125 ms y el servidor los actualiza al ritmo de su tarea global. La animación puede omitir fotogramas rápidos o en caso de lag.

## Limitaciones visuales

- El mapa tiene 128 × 128 píxeles. El icono conserva su proporción, ocupa hasta 112 × 112 píxeles y usa la paleta vanilla. El alfa de origen se convierte a visible o transparente con umbral de 128. Los bordes semitransparentes pueden endurecerse.
- En modo mapa cada observador ve un marco invisible orientado en la dirección cardinal más cercana. Los mapas ocupan aproximadamente un bloque y se anclan a la cuadrícula de Minecraft. La reacción acompaña al jugador de un bloque a otro. Se puede notar un salto al cruzar un límite de bloque, agacharse o cambiar de orientación. Al expirar, el mapa se retira de inmediato.
- En modo texto el símbolo gira hacia la cámara y el display interpola el movimiento, la entrada y la opacidad al salir. Algunos símbolos pueden cambiar si el cliente usa fuentes personalizadas.
- Los teletransportes de más de cuatro bloques, cambios de mundo, muertes y desconexiones retiran la reacción. Los techos bajos y otros bloques pueden ocultarla. Usa tercera persona para ver tu propia reacción.
- El alcance es Paper 26.2. La guía de pruebas separa las comprobaciones en Java de las que requieren un servidor y clientes en juego.

## Código fuente y pruebas

Abre esta carpeta como proyecto Maven con JDK 25. `mvn clean package` compila el proyecto, corre los casos automatizados y coloca el JAR en `target/`. Las fuentes están en `src/main/java` y las imágenes originales en `src/main/resources/emojis`. `crear_muestras.py` permite regenerar los iconos con Pillow. Añadir imágenes a un servidor instalado solo requiere soltarlas en `emojis/` y recargar.

Consulta [PRUEBAS.md](PRUEBAS.md) para ver los resultados y la guía multijugador.

