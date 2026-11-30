# Pruebas de EmojiCraft 0.2.0

El JAR fue compilado con JDK 25 contra Paper API 26.2.build.135-stable. El entorno tenía la API y sus dependencias en disco. Se ejecutó `dev.emojicraft.EmojiChecks` directamente con Java 25 y se empaquetó con la herramienta `jar` del JDK. El proyecto incluye `pom.xml` para reproducir la compilación con Maven cuando sus repositorios sean accesibles.

## Resultado automatizado

**14 de 14 casos aprobados.** Los casos se ejecutan en JVM con la API de Paper y verifican:

1. Configuración y validación de límites.
2. Nombres válidos y comandos reservados.
3. Las diez muestras y el descubrimiento automático de un PNG.
4. Archivos inválidos, truncados o con CRC incorrecto.
5. Límites de bytes, dimensiones, cantidad de emojis y número de entradas.
6. Colisión de nombres, claves YAML duplicadas y rutas fuera de la carpeta. La colisión de archivos con igual nombre salvo mayúsculas se verifica automáticamente cuando el sistema permite crear ambos.
7. Permiso general, permiso por emoji y duración personalizada.
8. Expiración, reemplazo y máximo de reacciones activas.
9. Cooldown y limitación de reintentos.
10. Lectura de una recarga válida y rechazo de YAML inválido.
11. Invocación de limpieza al retirar, expirar, perder o apagar una reacción.
12. Remuestreo proporcional, conversión a paleta y píxeles transparentes.
13. Lectura del registro de mapas y rechazo de identificadores duplicados.
14. Carga de los GIF incluidos, fases, transparencia, bucle y colisiones PNG/GIF.

Paper intentó descargar `mojang_26.2.jar`, pero el entorno no pudo resolver `piston-data.mojang.com`. El servidor no llegó a habilitar el plugin. La sincronización de entidades, el comportamiento de la recarga dentro de Paper y lo que se ve en cada cliente requieren la prueba siguiente.

## Prueba manual en Paper con dos jugadores

| Prueba | Pasos y resultado esperado |
|---|---|
| Arranque | Instala el JAR en Paper 26.2 con Java 25. La consola debe indicar trece emojis disponibles y generar YAML, PNG y `maps.dat`. |
| Mapa vanilla | A lanza `/emoji risa`. B mira a A desde unos cuatro bloques. Debe ver el icono por unos tres segundos, sin modificar la skin. A puede verlo en tercera persona. |
| Movimiento | Durante otra activación, A corre, salta y se agacha. B comprueba que el mapa acompaña a A. Repite cruzando un borde de chunk. |
| Cámaras | B rodea a A. El mapa debe reajustar su orientación cardinal. Si hay un tercer jugador, observa desde el lado opuesto al mismo tiempo. |
| Alcance | Baja `view-distance` a 8 y recarga. B comprueba que el mapa se oculta al alejarse y aparece si vuelve antes de que expire. |
| Permisos | Como B sin permisos de administración, ejecuta `/emoji reload` y `/emoji preview risa`. Ambos deben rechazarse. Configura un permiso para `risa` y verifica la concesión y la denegación. |
| Cooldown | Dispara `risa` y, tras más de 250 ms pero antes de 5 s, intenta `amor`. Debe indicar cuánto falta. Prueba nuevamente después de 5 s. |
| PNG nuevo | Copia un `gato.png` u otro PNG transparente, recarga y prueba el comando. Sustituye el PNG por otra imagen y comprueba el cambio después de recargar. |
| GIF vanilla | A usa /emoji corazon_latido. B comprueba que se anima y desaparece. Repite con A y B usando el mismo GIF al mismo tiempo. |
| Recarga inválida | Rompe temporalmente la sintaxis de un YAML y recarga. La recarga debe rechazarse y `/emoji risa` debe seguir disponible. Restaura el YAML. Coloca luego un PNG roto junto a uno válido y confirma que el válido carga. |
| Vista previa | A ejecuta `/emoji preview risa` en tercera persona. A ve la reacción y B no la ve. |
| Modo texto | Cambia `mode: text`, recarga y vuelve a probar. B debe ver un símbolo que gira hacia la cámara y se desvanece al salir. Vuelve a `mode: map`. |
| Mapas persistentes | Anota los IDs de `maps.dat`. Activa emojis repetidamente, recarga varias veces y reinicia Paper. Con el mismo número de emojis, los IDs deben coincidir. |
| Limpieza | Haz que A se desconecte, muera, cambie de mundo o se teletransporte lejos mientras tiene una reacción. B debe verla desaparecer. Desde consola inspecciona el mundo con `execute as @e[tag=emojicraft_visual] run data get entity @s id` cuando todas hayan terminado. No debe haber coincidencias. Reinicia Paper durante una reacción y vuelve a comprobarlo. |
| Concurrencia | Configura `max-active: 1`, recarga y activa una reacción con A. B debe esperar a que termine para activar la suya. Comprueba también que cada jugador puede tener una única reacción activa con `cooldown-seconds: 0`. |


## Revisión de ingreso a Winter’s Lab

Se verificaron la integridad del JAR, el formato de clases de Java 25 y la coincidencia de los recursos empaquetados con los originales. Los 14 casos aprobados corresponden a la entrega. Queda pendiente repetir la compilación y validar visibilidad, animación y recarga con clientes vanilla en Paper.

SHA-256 del JAR: `94ced7422669ad1cce184106ccabd348c6167e5172d298a771b6ed12c56dc3d7`
