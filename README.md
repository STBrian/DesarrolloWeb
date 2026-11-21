# Explicación Reto U11: Clave de Idempotencia para Creación de Alumnos

## 1. Diseño y Arquitectura de la Idempotencia

En HTTP, el método `POST` no es idempotente por definición. Retransmisiones provocadas por latencia de red, caídas momentáneas de conexión o reintentos automáticos del cliente pueden generar recursos duplicados en el servidor. Para solventar este problema sin recurrir a variables en memoria, se diseñó un mecanismo de clave de idempotencia respaldado directamente en PostgreSQL mediante el encabezado `Idempotency-Key`.

### A. Tabla (`solicitudes_idempotencia`)
Se añadió la migración Flyway `V3__crear_solicitudes_idempotencia.sql` que crea la estructura persistente:

```sql
CREATE TABLE solicitudes_idempotencia (
    clave VARCHAR(100) NOT NULL,
    huella VARCHAR(64) NOT NULL,
    alumno_id BIGINT NOT NULL,
    creado_en TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_solicitudes_idempotencia PRIMARY KEY (clave),
    CONSTRAINT fk_idempotencia_alumno FOREIGN KEY (alumno_id) REFERENCES alumnos(id)
);
```
* **`clave`**: Identificador único enviado por el cliente en el encabezado `Idempotency-Key` (generalmente un UUID o identificador de correlación).
* **`huella`**: Digest criptográfico (SHA-256) del contenido de la solicitud.
* **`alumno_id`**: Clave foránea al registro del alumno creado en la misma transacción (`alumnos(id)`).
* **`creado_en`**: Marca de tiempo para auditoría y posible depuración o expiración.

### B. Restricción Única
La restricción `CONSTRAINT pk_solicitudes_idempotencia PRIMARY KEY (clave)` establece una clave primaria y un índice único en PostgreSQL.
* Esta restricción delega la exclusión mutua al motor de base de datos relacional.
* Cuando dos transacciones simultáneas compiten por registrar la misma clave de idempotencia, el bloqueo de inserción sobre el índice único de PostgreSQL serializa la operación, impidiendo físicamente que coexistan dos registros con la misma clave.

### C. Huella del Contenido (*Payload Fingerprint*)
Para impedir que un cliente reemplace o reutilice accidentalmente una misma clave de idempotencia con una solicitud diferente, se calcula un resumen criptográfico SHA-256 sobre la representación canónica y normalizada de los atributos de entrada:

$$\text{huella} = \text{SHA-256}\Big(\text{matricula.strip().toUpperCase()} \parallel "|" \parallel \text{nombre.strip()} \parallel "|" \parallel \text{correo.strip().toLowerCase()}\Big)$$

* Si una solicitud subsecuente llega con la misma clave pero con un cuerpo diferente, la comparación $\text{huella}_{\text{nueva}} \neq \text{huella}_{\text{registrada}}$ detecta la alteración del contrato y rechaza la petición con código de conflicto.

### D. Transacción y Concurrencia
La creación del alumno y la inserción en `solicitudes_idempotencia` se ejecutan dentro del mismo límite transaccional atómico mediante propagación `REQUIRES_NEW` en `TransaccionIdempotente.java`:
1. Si la clave no ha sido registrada, se abre la transacción, se inserta el `Alumno` y se registra la clave con su huella.
2. Si dos hilos envían solicitudes simultáneas con la misma clave:
   * Ambas transacciones intentan escribir en PostgreSQL.
   * La transacción ganadora adquiere el bloqueo en el índice único y confirma los cambios.
   * La transacción perdedora es suspendida por PostgreSQL y, tras la confirmación de la primera, es abortada por violación de restricción única (`DataIntegrityViolationException` / `MatriculaDuplicadaException`).
   * La transacción perdedora se revierte de forma limpia y entra al bloque de recuperación: consulta el registro ya confirmado por la ganadora en `solicitudes_idempotencia`, valida que la huella coincida y devuelve el alumno creado por la primera sin arrojar un error al cliente.

### E. Respuesta de una Repetición
* **Misma clave y mismo contenido (huella idéntica)**:
  Se reproduce el resultado original retornando **`201 Created`** con el encabezado `Location: /api/v1/alumnos/{id}` y la representación JSON del alumno persistido previamente. No se vuelve a ejecutar la lógica de creación ni se insertan filas adicionales en `alumnos`.
* **Misma clave y distinto contenido (huella diferente)**:
  Se rechaza inmediatamente con **`409 Conflict`** (`CLAVE_IDEMPOTENCIA_CONFLICTO`) y detalle explicativo RFC 7807 (`ProblemDetail`), impidiendo la suplantación o reuso inconsistente de la clave.

---

## 2. Pruebas Automatizadas en PostgreSQL (`PostgresIntegrationTest.java`)

Se implementaron dos pruebas de integración contra una instancia real de PostgreSQL gestionada con Testcontainers:

### A. Dos solicitudes simultáneas con la misma clave
Mediante un `ExecutorService` de dos hilos coordinados con `CountDownLatch`:
1. Ambos hilos inician la creación del alumno en el mismo instante con la misma clave de idempotencia y el mismo payload.
2. Se verifica que **ningún hilo falle** (`errores.isEmpty()`).
3. Se verifica que **ambos hilos reciban respuesta exitosa** con el mismo ID de alumno (`resultados.get(0).id() == resultados.get(1).id()`).
4. Se verifica que en la tabla `alumnos` de PostgreSQL exista **exactamente un solo registro** persistido.
5. Se verifica que en `solicitudes_idempotencia` exista **exactamente un único registro** para esa clave.

### B. Dos solicitudes con igual clave pero distinto contenido
1. La primera solicitud crea un alumno exitosamente con una clave dada.
2. La segunda solicitud reenvía la misma clave pero con un payload diferente (distinta matrícula y nombre).
3. Se comprueba que la segunda llamada lance la excepción `IdempotenciaConflictoException` (mapeada a `409 Conflict` en HTTP).
4. Se verifica que el segundo alumno no exista en la base de datos de PostgreSQL.

---

## 3. ¿Por qué no resolverlo con una variable singleton en memoria?

1. **Escalamiento horizontal (Stateless)**: Una variable en memoria (e.g. `ConcurrentHashMap`) solo vive dentro de una única JVM. En un entorno con múltiples réplicas o balanceadores de carga, solicitudes concurrentes dirigidas a nodos diferentes no compartirían el mapa en memoria, duplicando el registro.
2. **Tolerancia a fallos y reinicios**: La memoria volátil se pierde ante caídas o reinicios del servicio. Al almacenar las claves en PostgreSQL, el estado de idempotencia es persistente y duradero.
3. **Atomicidad transaccional ACID**: Al estar la tabla en la misma base de datos relacional, la creación del recurso y el registro de la clave de idempotencia participan en la misma transacción o se coordinan mediante los mismos mecanismos de bloqueo de índices únicos de PostgreSQL.
