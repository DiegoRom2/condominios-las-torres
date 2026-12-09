# Condominios Las Torres — Control de acceso

API REST en **Java 21 + Spring Boot** para controlar quién entra y sale del condominio **Las Torres**: viviendas, residentes, visitantes registrados y la bitácora de la caseta de vigilancia.

> **Avance 3:** interfaz web con inicio de sesión y roles (Thymeleaf + Spring Security), base de datos **PostgreSQL en Neon** y despliegue en **Render**.

**Demo en línea:** https://condominios-las-torres.onrender.com (el plan gratuito tarda cerca de un minuto en despertar)

## ¿Qué hace?

- Las personas que viven en el condominio **solicitan su cuenta** subiendo un comprobante de domicilio; la administración lo revisa y **aprueba o rechaza**, y se les avisa por **correo**. Al aprobarse, la cuenta se **activa con un enlace** que llega a ese correo.
- Registra las **viviendas** (torre, número interior y piso); en pantalla, la sección se llama **Torres**.
- Registra a los **residentes** de cada vivienda.
- Cada residente da de alta a sus **visitantes registrados** desde su propia cuenta.
- **Registrado** y **autorizado** no son lo mismo: el residente *registra* a quien puede visitarlo, y el guardia *autoriza* su entrada y su salida en la caseta ("Autorizar entrada" y "Autorizar salida").
- El guardia autoriza la **entrada** y la **salida** de cada visitante y puede consultar **quién está dentro** en este momento. La **caseta es la página de inicio** del administrador y del guardia, con contadores arriba (visitantes dentro, viviendas, residentes y visitantes registrados).
- Antes de autorizar una salida se pide confirmar, y si se autorizó por error se puede **anular la salida** desde la bitácora.
- **Todas las tablas se ven igual y tienen una flechita en cada columna** para ordenar (ascendente o descendente) y filtrar: Bitácora, Dentro del condominio (caseta), Visitantes, Residentes, Torres, las dos tablas de Solicitudes de cuenta, y Mis visitantes, Historial de visitas y Mis pases QR del residente. Donde sale la vivienda, el encabezado **Vivienda** agrupa Torre y Número interior; las fechas se parten en **Fecha** y **Hora**.
  - Los filtros se combinan y "Quitar filtros" los borra todos (en Solicitudes, cada tabla tiene los suyos).
  - **Torre**: una sola letra (A-Z; si se escribe en minúscula se pasa a mayúscula). **Número interior**: solo números, máximo 3.
  - **Hora**: rango "Desde – Hasta" de 00:00 a 23:00 del día elegido (por defecto, hoy; es el mismo día que el filtro de Fecha). "Hasta" incluye toda esa hora, y si es menor que "Desde" el rango llega a la madrugada del día siguiente (por ejemplo, de 22:00 a 02:59). Ordenar por hora toma en cuenta el día.
  - Casillas **"Solo sin apellido materno"** y **"Solo sin placas"**.
  - Si se escribe un dato que no puede existir (una torre que no hay, un piso con letras, una fecha futura), sale la ventana **"Ingresa un dato válido"** con la lista de los datos que hay que corregir, en el orden de las columnas.
- **Exportar PDF** (rojo tenue) y **Exportar Excel** (verde tenue), de la bitácora y de los visitantes, respetan el orden y los filtros que tiene la tabla.
- En los formularios (Solicitar cuenta, Nuevo residente, Registrar visitante y Nueva vivienda) los campos obligatorios llevan un **asterisco rojo** (\*), con la nota "\* Campo obligatorio"; los demás dicen "(opcional)".
- Nombre, **apellido paterno** y **apellido materno** (opcional) se guardan por separado. El teléfono se escribe con la lada **+52** fija y se guardan solo los 10 dígitos.
- Cuando entra un visitante, su residente recibe un **aviso por correo** (lo puede apagar en "Mi cuenta").
- El residente puede generar un **pase con QR** para su visita: le manda un enlace, la visita lo abre en su dispositivo (celular, tableta…) y ahí aparece un **QR que cambia cada 30 segundos**; el guardia lo escanea y registra la entrada desde ahí.
- En **Mis pases QR** cada pase dice su estado (Vigente, Programado, Usado, Cancelado, Rechazado o Vencido) y, si no sirvió, el **motivo**. Con **Ver** se abre la página del pase: quién lo rechazó o canceló (guardia, admin o tú), cuándo y por qué.
- Cualquier usuario puede subir su **foto de perfil** desde "Mi cuenta", con la cámara o la galería del celular.

### Reglas de negocio

- No puede haber dos viviendas con la misma torre y número.
- La torre es **una sola letra** de la A a la Z (se guarda en mayúscula), el número interior lleva **solo números, máximo 3** (7, 12 o 101) y el piso es **un solo número del 1 al 9**. Se revisa en el formulario, en la API y en los filtros de las tablas.
- No se borra una vivienda con residentes, ni un residente con visitantes registrados.
- Dos residentes no pueden compartir correo.
- **Máximo 2 residentes por vivienda.** Se revisa cuando la administración crea un residente o lo cambia de vivienda, cuando alguien solicita su cuenta (si la vivienda está llena se le avisa de inmediato) y al aprobar la solicitud. En los formularios, las viviendas llenas salen como "(completa)". El número se cambia en `application.properties` (`condominio.maximo-residentes-por-vivienda`).
- Solo un residente existente puede registrar visitantes.
- Un visitante no puede entrar dos veces sin haber salido, ni registrar dos salidas del mismo acceso.
- Solo se puede **anular la última salida** de un visitante, y solo si no ha vuelto a entrar y sigue registrado; al anularla, el visitante vuelve a aparecer dentro.
- La bitácora guarda la torre, el número interior y el piso **como estaban al momento de la entrada**, aunque después cambie la vivienda.
- No se borra un visitante mientras está dentro del condominio.
- Una cuenta de residente solo se activa cuando la administración revisa su comprobante y la aprueba **y** la persona abre el enlace de activación de su correo.
- El enlace de activación sirve **una sola vez** y caduca en **48 horas**; si se reenvía, los anteriores dejan de servir.
- El comprobante debe ser PDF, JPG o PNG de máximo 2 MB; el tipo se revisa por el contenido del archivo, no por su extensión.
- La foto de perfil debe ser PNG o JPG de máximo **8 MB** y 40 megapíxeles; también se revisa por su contenido.
- Un residente solo puede ver y modificar a **sus propios** visitantes.
- La foto de perfil solo la ven su dueño, la administración y la caseta.
- Solo se avisa la llegada de visitas a residentes con cuenta activada y avisos encendidos.
- Si se borra a un residente, su cuenta deja de funcionar.
- Un pase QR sirve **solo el día elegido** (hoy o hasta 30 días después) y **una sola vez**. Deja de servir si el residente lo cancela, si la caseta lo rechaza o si el residente quita al visitante de su lista.
- **Un pase a la vez:** un visitante no puede tener dos pases sin usar para el mismo día. Cuando el primero se usa (o se cancela), ya se puede generar otro, por ejemplo si la visita vuelve en la tarde.
- Si el guardia autoriza **a mano** la entrada de alguien que tiene un pase QR para hoy, ese pase queda como **usado**: así no puede volver a entrar con él después de salir. En la caseta, esas visitas salen marcadas con "(tiene pase QR para hoy)" y, al elegirlas, aparece un aviso para que escaneen el QR.
- El enlace del pase se queda guardado en el **primer dispositivo que lo abre**; en otro dispositivo no se abre (el residente puede usar **"Liberar pase QR"** si la visita cambia de dispositivo).
- El QR cambia cada 30 segundos: una captura de pantalla de más de un minuto ya no sirve.

## Usuarios y roles

El sistema pide iniciar sesión. Hay tres roles:

| Rol | Usuario inicial | Qué puede hacer |
|---|---|---|
| Administrador | `admin` | Todo. Menú: **Caseta** (su inicio), **Visitantes** y **Viviendas ▾** (Residentes y Torres). **Solicitudes de cuenta** es un botón en Residentes, debajo de "Nuevo residente"; el número de solicitudes pendientes sale en Viviendas, en Residentes y en ese botón. También Swagger |
| Guardia | `guardia` | Menú: **Caseta** (su inicio). Autorizar entradas y salidas, anular una salida y consultar la bitácora (botón "Ver bitácora") |
| Residente | (cada quien crea la suya en `/registro`) | Menú: **Mis visitantes** y **Mis pases QR**. Registrar a sus visitantes, generar pases QR, ver su historial de visitas y elegir si recibe avisos de llegada |

Los tres roles tienen la pantalla **Mi cuenta** (`/mi-cuenta`, clic en tu nombre en la barra) para subir o quitar su foto de perfil.

Las contraseñas se guardan cifradas con BCrypt. Los dos usuarios iniciales se crean la primera vez que arranca la aplicación, con las contraseñas de las variables de entorno `ADMIN_PASSWORD` y `GUARDIA_PASSWORD`. Si no están definidas, se genera una contraseña al azar que aparece una sola vez en el log de arranque.

La API (`/api/v1/...`) usa los mismos usuarios con autenticación HTTP Basic.

### Registro de residentes

1. La persona entra a `/registro`, llena sus datos, elige usuario y contraseña, y sube su comprobante de domicilio.
2. La solicitud queda **pendiente**; si intenta iniciar sesión, se le indica que su cuenta está en revisión.
3. El administrador la revisa en **Viviendas ▾ → Residentes → Solicitudes de cuenta**, abre el comprobante y la **aprueba** o la **rechaza** con un motivo. En ambos casos se le envía un correo.
4. Al aprobarla se crea su cuenta **sin activar**, y el correo trae el botón **Activar mi cuenta**. Si intenta iniciar sesión antes (con su contraseña correcta), se le recuerda que falta activarla.
5. El enlace abre `/activar`, que muestra un botón; la cuenta se activa al presionarlo y ya puede iniciar sesión.
6. Si el enlace se perdió o caducó, el administrador usa **Reenviar enlace de activación** en el detalle de la solicitud.

¿Por qué un enlace? Así se comprueba que el correo es de verdad de quien pidió la cuenta. ¿Y por qué un botón en vez de activar con solo abrir el enlace? Algunos programas de correo (Outlook, por ejemplo) abren solos los enlaces para revisarlos; si eso activara la cuenta, gastarían el enlace antes que la persona.

Detalles del enlace (tabla `tokens_activacion`):

- El token son 32 bytes al azar de `SecureRandom`. En la base solo se guarda su **hash SHA-256**, así que con una copia de la base no se puede armar un enlace válido.
- Caduca a las 48 horas y sirve una vez. Si es inválido, ya se usó o ya caducó, el mensaje es el mismo, para no dar pistas.
- Las cuentas que ya existían antes de este cambio (admin, guardia y residentes aprobados) quedaron activadas automáticamente.
- Si el correo no se pudo enviar (Brevo sin configurar o caído), el administrador ve el enlace en el mensaje de la aprobación, para hacérselo llegar a la persona por otro medio. Así también se puede probar en local sin Brevo.

El formulario público de `/registro` **no** manda correos: si los mandara, cualquiera podría usarlo para enviar mensajes a direcciones ajenas.

Los comprobantes se guardan en la base de datos (tabla `archivos`), porque el disco del servidor en Render se borra en cada despliegue.

### Correos

Se envían con la API HTTP de [Brevo](https://www.brevo.com) (plan gratuito: 300 correos al día). No se usa SMTP porque el plan gratuito de Render bloquea esos puertos. Si no se configuran las variables, el sistema funciona igual y los correos solo se escriben en el log.

| Correo | Cuándo se envía |
|---|---|
| Cuenta aprobada (con enlace de activación) | Al aprobar una solicitud, o al reenviar el enlace |
| Solicitud rechazada (con el motivo) | Al rechazar una solicitud |
| Llegó tu visita (nombre, hora de entrada y motivo) | Cuando el guardia registra la entrada de un visitante |

Todo el texto que escribe un usuario (nombres, motivo, etc.) se escapa con `Correos.seguro()` antes de meterlo al HTML del correo.

### Aviso de llegada de visitantes

- Se envía **en segundo plano** (`@Async`), para que el guardia no espere a Brevo.
- Se envía **solo si la entrada se guardó** (`@TransactionalEventListener` en la fase `AFTER_COMMIT`). Si el registro falla, por ejemplo porque el visitante ya estaba dentro, no sale nada.
- Solo le llega al residente si tiene cuenta, la activó y tiene los avisos encendidos (se cambian en **Mi cuenta**). A los residentes sin cuenta no se les escribe, porque nadie confirmó que ese correo sea suyo.
- Aplica igual en la pantalla de la caseta y en la API (`POST /api/v1/accesos/entrada`).
- Los hilos son pocos por el límite de 512 MB de Render (`spring.task.execution.pool.*`: 2 hilos y una fila de 100 avisos). Si la fila se llena, el aviso se descarta y se anota en el log; la entrada queda registrada de todos modos.

### Foto de perfil

- Se sube en **Mi cuenta** con dos botones: **Tomar foto** (`capture="user"`, abre la cámara frontal) y **Elegir una foto** (galería o archivos). Son dos porque en Android 14 y 15 Chrome ya no deja escoger con un solo campo: si solo acepta imágenes abre directo la galería, y con `capture` abre solo la cámara. En la computadora solo aparece "Elegir una foto".
- Debe ser PNG o JPG (se revisa la firma del archivo con `Archivos.detectarTipo()`), de máximo 8 MB. Las medidas se revisan **antes** de decodificar la imagen: más de 40 megapíxeles se rechaza, para que un archivo pequeño que dice ser gigante no acabe con la memoria del servidor.
- Se recorta al centro, se reduce a **256x256** con ImageIO y se guarda de nuevo como JPEG. Al volver a codificarla se borran los metadatos EXIF, entre ellos la **ubicación GPS**. Antes se lee la orientación del EXIF para girar la foto, porque si no las fotos de celular saldrían de lado.
- Se guarda en la tabla `archivos`, no en disco. La foto anterior se borra al subir otra.
- Se sirve en `GET /cuentas/{id}/foto`, y solo para su dueño, ADMIN o GUARDIA; a cualquier otro se le responde 404. Lleva `Cache-Control: private, max-age=300`. Los comprobantes, en cambio, usan `no-store`.
- Se ve en la barra superior, en Mi cuenta y en la lista de residentes del administrador.

### Pases de entrada con QR que cambia

1. En **Mis visitantes**, el residente da clic en **Generar Pase QR** junto a su visita y elige el día.
2. El sistema genera un código al azar (`Tokens.generar()`, 256 bits) y le da al residente un **enlace**: `https://.../pase/CODIGO`. Lo **comparte** (WhatsApp, correo…) con el menú del celular (Web Share API) o lo copia.
3. La visita abre el enlace y da clic en **Abrir mi pase**: el pase se queda guardado en **ese dispositivo** con una cookie. Ahí aparece un **QR que cambia cada 30 segundos**; la página le pide el nuevo al servidor cada vez que se acaba el tiempo.
4. En la caseta, el guardia escanea el QR con la cámara de su celular (con su sesión iniciada; si no la tiene, inicia sesión y regresa solo al pase). Ve el nombre de la visita, a quién visita y si el pase es válido.
5. El guardia pide una identificación y:
   - **Autoriza la entrada**: se usa la misma lógica de la caseta (no puede entrar si ya está dentro y al residente le llega el aviso de llegada) y el pase queda **usado**. La página de la visita cambia sola a "Ya entraste".
   - O lo **rechaza** con un motivo, si la persona no es la del pase: el pase se cancela y al residente le llega un correo. Se guarda quién lo rechazó (`cancelado_por`: GUARDIA o ADMIN; RESIDENTE si lo canceló el residente) para mostrarlo en Mis pases QR.

Cómo cambia el QR (`CodigosTemporales`, la misma idea que TOTP de las apps de verificación en dos pasos):

```
intervalo = segundos desde 1970 / 30          (cambia cada 30 segundos)
código    = HMAC-SHA256(clave secreta, idPase + ":" + intervalo)   (12 caracteres)
QR        = https://.../caseta/pase?p=ID&t=CÓDIGO
```

- El código lo calcula siempre el **servidor**: la clave nunca sale de ahí y no depende de la hora del dispositivo. La clave se toma de la variable de entorno `PASES_SECRETO` (opcional; si no está, se genera una al azar al arrancar).
- Al **escanear** se acepta el código actual y el anterior (hasta 1 minuto). Al **registrar o rechazar**, el guardia tiene hasta 10 minutos, por si tarda revisando la identificación.

Seguridad:

- **Captura de pantalla:** deja de servir en menos de un minuto.
- **Enlace reenviado:** en otro dispositivo sale "ya se abrió en otro dispositivo" y no se ve el QR.
- **Vista previa de WhatsApp:** WhatsApp abre los enlaces solo para armar la vista previa. Por eso abrir el pase es un botón (POST) y no basta con visitar el enlace (GET); si no, el pase se quedaría ligado al servidor de WhatsApp.
- En la tabla `pases` solo se guarda el **hash SHA-256** del enlace y de la cookie del dispositivo. Por eso el enlace se muestra **una sola vez**, al crearlo; si se pierde, se cancela el pase y se genera otro.
- Solo GUARDIA y ADMIN pueden abrir `/caseta/pase`; cualquier otra persona que escanee el QR llega al inicio de sesión.
- Al registrar la entrada, el pase se bloquea en la base (`PESSIMISTIC_WRITE`): si dos guardias lo escanean a la vez, solo uno registra la entrada.
- Un pase sirve una sola vez, y el guardia siempre revisa la identificación.

## Estructura del proyecto

```
src/main/java/mx/unam/aragon/tsp/lastorres/condominios
├── controllers      → endpoints REST (/api/v1/...)
├── webController    → pantallas web (Thymeleaf)
├── seguridad        → inicio de sesión y permisos por rol (Spring Security)
├── services         → envío de correos (Brevo), avisos de llegada y tareas en segundo plano
├── core/services    → interfaz del servicio de notificaciones
├── businessLayer    → reglas de negocio de cada módulo
├── dtos             → XDto (respuesta) y XDtoIn (entrada con validaciones)
├── entities         → tablas de la base de datos (JPA)
├── repositories     → acceso a la base de datos (JpaRepository)
├── exceptions       → NoEncontradoException (404), ReglaNegocioException (409)
└── helpers          → Mappers, DatosIniciales, ManejadorDeErrores, Archivos, Correos, Imagenes, Tokens,
                       Tabla/Consulta/Resultado (ordenar y filtrar las tablas), Nombres y Telefonos
```

## Diagramas

GitHub dibuja estos diagramas directamente (están escritos en [Mermaid](https://mermaid.js.org)).

### 1. Arquitectura

Quién usa el sistema y por qué capas pasa cada petición. Es la misma aplicación en Render y en Docker local; en local, la base es un PostgreSQL dentro de Docker en lugar de Neon.

```mermaid
flowchart LR
    subgraph Usuarios
        R["Residente<br/>(celular o PC)"]
        G["Guardia<br/>(caseta)"]
        A["Administrador"]
        V["Visita<br/>(su celular, sin cuenta)"]
        P["Postman y k6<br/>(API REST)"]
    end

    subgraph App["Spring Boot en Render (contenedor Docker)"]
        direction TB
        SEC["seguridad<br/>Spring Security: sesión y roles"]
        WEB["webController<br/>páginas con Thymeleaf"]
        API["controllers<br/>API REST /api/v1"]
        BL["businessLayer<br/>reglas de negocio"]
        HLP["helpers<br/>tablas, QR, códigos de 30 s, archivos"]
        SRV["services<br/>correos, avisos y reportes PDF/Excel"]
        REP["repositories<br/>Spring Data JPA"]
        SEC --> WEB
        SEC --> API
        WEB --> BL
        API --> BL
        BL --> HLP
        BL --> SRV
        BL --> REP
    end

    DB[("PostgreSQL<br/>en Neon")]
    BREVO["Brevo<br/>API de correo"]

    R -->|HTTPS| SEC
    G -->|HTTPS| SEC
    A -->|HTTPS| SEC
    V -->|HTTPS| SEC
    P -->|HTTP Basic| SEC
    REP -->|JDBC| DB
    SRV -->|HTTPS| BREVO
    BREVO -.->|correo| R
```

### 2. Modelo de datos

Las tablas que crea Hibernate y cómo se relacionan (solo las columnas principales).

```mermaid
erDiagram
    VIVIENDAS ||--o{ RESIDENTES : "viven ahí (máximo 2 activos)"
    VIVIENDAS ||--o{ SOLICITUDES_REGISTRO : "piden vivir ahí"
    RESIDENTES |o--o| USUARIOS : "su cuenta (rol RESIDENTE)"
    RESIDENTES ||--o{ VISITANTES : "registra"
    VISITANTES ||--o{ ACCESOS : "entradas y salidas"
    VISITANTES ||--o{ PASES : "pases QR"
    SOLICITUDES_REGISTRO ||..|| ARCHIVOS : "comprobante de domicilio"
    USUARIOS |o..o| ARCHIVOS : "foto de perfil"
    USUARIOS ||--o{ TOKENS_ACTIVACION : "enlace para activar la cuenta"

    VIVIENDAS {
        int id PK
        string torre "una letra, A a Z"
        string numero "máximo 3 cifras"
        int piso "1 a 9"
        boolean activo
    }
    RESIDENTES {
        int id PK
        string nombre
        string apellido_paterno
        string apellido_materno
        string correo
        string telefono
        int vivienda_id FK
        boolean activo
    }
    USUARIOS {
        int id PK
        string usuario
        string contrasena "BCrypt"
        string rol "ADMIN, GUARDIA o RESIDENTE"
        int residente_id FK
        int foto_id FK
        boolean correo_verificado
        boolean avisos_llegada
    }
    TOKENS_ACTIVACION {
        int id PK
        int usuario_id FK
        string hash "SHA-256 del enlace"
        datetime expira
        datetime fecha_uso
    }
    SOLICITUDES_REGISTRO {
        int id PK
        string nombre
        string usuario
        string contrasena "BCrypt"
        int vivienda_id FK
        int comprobante_id FK
        string estado "PENDIENTE, APROBADA o RECHAZADA"
        datetime fecha_solicitud
        datetime fecha_revision
        string revisado_por
        string motivo_rechazo
    }
    VISITANTES {
        int id PK
        string nombre
        string apellido_paterno
        string apellido_materno
        string placas
        int residente_id FK
        boolean activo
    }
    ACCESOS {
        int id PK
        int visitante_id FK
        string nombre_visitante "copia al entrar"
        string torre "copia al entrar"
        string numero "copia al entrar"
        int piso "copia al entrar"
        string motivo
        datetime fecha_entrada
        datetime fecha_salida "vacía si sigue dentro"
    }
    PASES {
        int id PK
        int visitante_id FK
        string codigo_hash "SHA-256 del enlace"
        date fecha "día en que sirve"
        string dispositivo_hash "primer dispositivo que lo abrió"
        datetime fecha_uso
        datetime fecha_cancelacion
        string motivo_cancelacion
        string cancelado_por "RESIDENTE, GUARDIA o ADMIN"
    }
    ARCHIVOS {
        int id PK
        string nombre
        string tipo "PDF, PNG o JPG"
        int tamano
        bytea datos "el archivo"
        datetime fecha_subida
    }
```

- En `ACCESOS` se copian el nombre y la vivienda al momento de entrar, para que la bitácora no cambie si después se editan esos datos.
- Los archivos se guardan en la base (tabla `ARCHIVOS`), no en disco, porque el disco de Render se borra en cada despliegue.

### 3. Pase QR: de que se genera a que la visita entra

```mermaid
sequenceDiagram
    autonumber
    actor R as Residente
    participant S as Servidor (Spring Boot)
    actor V as Visita (su celular)
    actor G as Guardia (caseta)
    participant B as Brevo (correo)

    R->>S: Generar pase QR para su visita y el día
    S->>S: Revisa que no tenga otro pase sin usar ese día<br/>y guarda solo el hash del enlace
    S-->>R: Enlace secreto (se muestra una sola vez)
    R->>V: Le comparte el enlace (WhatsApp, correo…)
    V->>S: Abre el enlace y toca «Abrir mi pase»
    S->>S: Liga el pase a ese dispositivo (cookie)
    loop Cada 30 segundos
        S-->>V: QR nuevo con /caseta/pase?p=id&t=código<br/>código = HMAC-SHA256(clave secreta, id e intervalo)
    end
    G->>S: Escanea el QR con la cámara de la caseta
    S->>S: ¿El código es del intervalo actual o del anterior?<br/>¿El pase es de hoy y no se ha usado?
    S-->>G: Visitante, vivienda y estado del pase
    alt El guardia autoriza la entrada
        G->>S: Autorizar entrada
        S->>S: Registra el acceso y marca el pase como Usado
        S->>B: Aviso de llegada (en segundo plano)
        B-->>R: Correo «Llegó tu visita»
        S-->>V: Al pedir el siguiente QR, su página muestra «Ya entraste»
    else El guardia rechaza el pase
        G->>S: Rechazar con un motivo
        S->>S: Cancela el pase (cancelado_por = GUARDIA)
        S->>B: Aviso de pase rechazado
        B-->>R: Correo con el motivo
    end
```

Si la visita llega sin celular, el guardia la autoriza a mano desde la caseta; si tenía un pase para hoy, ese pase también queda como Usado.

## ¿Cómo se echa a andar?

Requisitos: **JDK 21** y una base de datos PostgreSQL (el proyecto usa [Neon](https://neon.tech)).

Las credenciales **no** están en el código: se leen de tres variables de entorno.

| Variable | Ejemplo |
|---|---|
| `DB_URL` | `jdbc:postgresql://HOST/neondb?sslmode=require` |
| `DB_USER` | `neondb_owner` |
| `DB_PASSWORD` | la contraseña de la base |
| `ADMIN_PASSWORD` / `GUARDIA_PASSWORD` | contraseñas de los usuarios iniciales |
| `BREVO_API_KEY` | llave de la API de Brevo (opcional) |
| `MAIL_FROM` | correo remitente verificado en Brevo (opcional) |
| `PASES_SECRETO` | clave para los QR que cambian (opcional; si no está, se genera al arrancar) |

En Windows se configuran una sola vez con `setx DB_URL "..."` (y lo mismo para las otras dos); después hay que reabrir la terminal o VS Code.

Al arrancar por primera vez, Hibernate crea las tablas y se cargan datos de ejemplo.

```bash
# Linux / Mac
./gradlew bootRun

# Windows
gradlew.bat bootRun
```

El sistema queda en `http://localhost:8081` (otro puerto: variable de entorno `PORT`).

- Swagger para probar desde el navegador: `http://localhost:8081/swagger-ui.html`
- Colección de Postman: `postman/LasTorres.postman_collection.json` (ver abajo)

### Pruebas automáticas

```bash
./gradlew test        # Windows: gradlew.bat test
```

Usan una base de datos H2 en memoria, así que no tocan Neon ni hace falta configurar nada. El envío de correos se simula para revisar qué se habría mandado.

| Clase | Qué prueba |
|---|---|
| `ActivacionCuentaTests` | La cuenta aprobada no inicia sesión hasta abrir el enlace. También: el token se guarda como hash, sirve una vez, caduca en 48 h, al reenviarlo se invalidan los anteriores, el GET no gasta el token y el login avisa "falta activar" |
| `AvisoLlegadaTests` | El correo de llegada trae nombre, hora y motivo, sale en otro hilo y escapa el HTML. No sale si los avisos están apagados, si no hay cuenta activada o si la entrada no se guardó |
| `FotoPerfilTests` | La foto se guarda como JPEG de 256x256 y sin GPS, con límites de 8 MB y 40 MP. Solo PNG/JPG; la anterior se borra; permisos (dueño/ADMIN/GUARDIA sí, otro residente 404); caché de 5 min |
| `ImagenesTests` | Recorte y reescalado, orientación EXIF (en ambos órdenes de bytes), borrado de metadatos y rechazo de imágenes gigantes o dañadas |
| `ReporteControllerTests` | Reportes PDF y Excel, y sus permisos |
| `PasesTests` | Pases QR: un solo uso, solo el día elegido, un pase sin usar por visitante y día, la entrada a mano gasta el pase de hoy, QR que cambia, primer dispositivo, cancelar, liberar y rechazar en la caseta; quién lo rechazó o canceló y por qué, filtros de Mis pases QR (estado, motivo, días futuros) y que nadie vea pases ajenos |
| `ApellidosTests` | Nombre, apellido paterno y apellido materno por separado; el materno es opcional |
| `BitacoraTests` | La bitácora guarda torre, número y piso por separado; solo se anula la última salida y el visitante vuelve a aparecer dentro |
| `TablaTests` | Ordenar en español (sin importar acentos), número interior como número, filtros combinados, torre de una letra que exista, número de máximo 3 cifras, piso y fecha inválidos, teléfono con o sin +52 |
| `ViviendaReglasTests` | Torre de una letra, número interior de máximo 3 cifras y piso del 1 al 9 (formulario y API) |
| `FiltrosNuevosTests` | Casillas "Solo sin ...", lista de opciones, rango de horas (incluye toda la hora de "Hasta", cruza la medianoche, por defecto es hoy), ordenar por hora con todo y día, días futuros y dos tablas en la misma página sin mezclar sus filtros |
| `FiltrosTablasTests` | Todas las tablas con flechitas y el grupo Vivienda, la ventana "Ingresa un dato válido", "Sin resultados", el rango de horas en la bitácora, Solicitudes desde Residentes y los reportes con filtros |
| `LimiteResidentesTests` | Máximo 2 residentes por vivienda: al crear, al cambiar de vivienda, al solicitar la cuenta y al aprobarla |
| `CorreosYRegistroTests` | Los correos se ven bien en cualquier bandeja (botón y párrafos) y la contraseña del registro va de 8 a 12 caracteres |
| `MenuYTextosTests` | La caseta como inicio (con contadores), el menú de cada rol, "Volver a Residentes" en Solicitudes, los asteriscos de los campos obligatorios y el teléfono con lada |

### Pruebas con Postman

La colección tiene 55 peticiones con pruebas automáticas: seguridad (sin usuario, contraseña incorrecta, guardia sin permiso), CRUD de viviendas (incluidos la torre de una letra, el número de máximo 3 cifras y el piso del 1 al 9), residentes y visitantes, reglas de negocio de la caseta (incluido anular una salida) y descarga de reportes, también con filtros.

1. En Postman: **Import** → elige el archivo de la colección.
2. En la pestaña **Variables** de la colección, escribe en **Current value** la contraseña de `admin` (`contrasena`) y la de `guardia` (`contrasenaGuardia`). No las pongas en *Initial value*, porque esa columna se guarda en el archivo.
3. Ajusta `baseUrl` (`http://localhost:8081` o la URL de Render).
4. Clic derecho en la colección → **Run collection** → **Run**.

La colección crea una vivienda, un residente y un visitante de prueba y al final los borra. Se recomienda correrla contra Docker (`docker compose up`), que usa una base de datos aparte.

### Con Docker

`docker-compose.yml` levanta todo en una sola computadora, con su **propia base de datos PostgreSQL** (no toca Neon):

```bash
docker compose up --build     # construye y arranca todo en http://localhost:8081
docker compose down           # borra los contenedores (los datos se conservan)
docker compose down -v        # borra también los datos de la base local
```

Las contraseñas de `admin` y `guardia` salen de las variables de entorno `ADMIN_PASSWORD` y `GUARDIA_PASSWORD` de tu computadora.

Para correr solo la imagen contra otra base de datos:

```bash
docker build -t condominios-las-torres .
docker run -p 8081:8081 -e DB_URL="..." -e DB_USER="..." -e DB_PASSWORD="..." condominios-las-torres
```

## Endpoints

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/api/v1/viviendas` | Lista de viviendas |
| GET | `/api/v1/viviendas/{id}` | Una vivienda |
| POST | `/api/v1/viviendas` | Crear vivienda |
| PUT | `/api/v1/viviendas/{id}` | Actualizar vivienda |
| DELETE | `/api/v1/viviendas/{id}` | Borrar vivienda |
| GET / POST | `/api/v1/residentes` | Listar / crear residentes |
| GET / PUT / DELETE | `/api/v1/residentes/{id}` | Consultar / actualizar / borrar |
| GET / POST | `/api/v1/visitantes` | Listar / crear visitantes |
| GET / PUT / DELETE | `/api/v1/visitantes/{id}` | Consultar / actualizar / borrar |
| GET | `/api/v1/accesos` | Bitácora completa (más reciente primero) |
| GET | `/api/v1/accesos/dentro` | Visitantes dentro en este momento |
| GET | `/api/v1/accesos/{id}` | Un acceso |
| POST | `/api/v1/accesos/entrada` | Autorizar entrada |
| PUT | `/api/v1/accesos/{id}/salida` | Autorizar salida |
| PUT | `/api/v1/accesos/{id}/anular-salida` | Anular la última salida de un visitante (vuelve a quedar dentro) |
| GET | `/api/v1/reportes/bitacora/pdf` · `/excel` | Bitácora en PDF o Excel (`?soloDentro=true` para solo quien está dentro) |
| GET | `/api/v1/reportes/visitantes/pdf` · `/excel` | Visitantes registrados en PDF o Excel |

Los reportes aceptan el mismo orden y filtros que las tablas, por ejemplo `?torre=A&piso=1&orden=visitante&dir=desc`, `?entrada=2026-12-07` (día exacto), `?entrada=2026-12-07&entradaDesde=22&entradaHasta=2` (de las 22:00 a las 02:59 del día siguiente) o `?estado=Dentro`.

### Ejemplos de cuerpo (JSON)

```json
// POST /api/v1/residentes
{ "nombre": "María", "apellidoPaterno": "Pérez", "apellidoMaterno": "Gómez", "correo": "maria@ejemplo.com", "telefono": "5512345678", "viviendaId": 2 }

// POST /api/v1/accesos/entrada
{ "visitanteId": 2, "motivo": "Entrega de paquete" }
```

### Respuesta de error

```json
{ "estatus": 400, "mensaje": "Los datos enviados no son válidos", "detalles": ["correo: El correo no tiene un formato válido"] }
```

## Equipo

**Las Torres** — UNAM, FES Aragón.

| Integrantes |
|---|
| Ovando Sánchez Paulina |
| Romero Gonzalez Diego |
| Román Zarza Samuel Iván |
| Yañez Medina Victor Enrique |
