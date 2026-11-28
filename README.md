# Sistema - Unidad 12

**Nota de entrega:** El respositorio contiene una rama `main` principal que fue usada para desarrollar todo el proyecto. El repositorio contiene una rama `retoUXX` para cada reto de cada unidad desde la unidad 1 (`retoU1`) hasta la unidad 12 (`retoU12`).


## 1. Instrucciones de Ejecución desde Carpeta Limpia

### A. Requisitos de Entorno y Compatibilidad de JDK
* **Java 21 (LTS)**: Utilizado para la compilación del código fuente y ejecución de pruebas locales. En el archivo `pom.xml`, el compilador está configurado mediante `<maven.compiler.release>21</maven.compiler.release>`, lo que garantiza que el bytecode generado sea compatible con Java 21 y no utilice características experimentales o preview.
* **Java 25**: Utilizado en el empaquetado del contenedor Docker mediante la imagen base oficial `eclipse-temurin:25-jre` ([Dockerfile](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/Dockerfile)). El runtime de Java 25 ejecuta de forma nativa el bytecode compilado para Java 21 gracias a la compatibilidad hacia atrás de la JVM.
* **Gestor de entorno (Linux/macOS)**:
  ```bash
  # Establecer JDK de compilación (ejemplo con OpenJDK 21)
  export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
  # O si se compila con JDK 25:
  # export JAVA_HOME=/usr/lib/jvm/java-25-openjdk
  ```

---

### B. Construcción del Proyecto
Para descargar dependencias, compilar y empaquetar el artefacto JAR ejecutable:
```bash
./mvnw clean package -DskipTests
```
El archivo JAR generado se ubicará en:
`target/backend-academico-0.0.12-SNAPSHOT.jar`

---

### C. Ejecución de Pruebas Automatizadas
El proyecto cuenta con pruebas unitarias, pruebas de seguridad web MVC con filtros reales y pruebas de integración con PostgreSQL real mediante Testcontainers:
```bash
./mvnw test
```
Para ejecutar una clase de prueba específica:
```bash
# Pruebas de seguridad y filtros
./mvnw test -Dtest=SeguridadTest

# Pruebas de persistencia e integración con PostgreSQL
./mvnw test -Dtest=PostgresIntegrationTest
```

---

### D. Inicio del Sistema
Existen dos modalidades para iniciar el sistema:

#### Opción 1: Entorno de Contenedores con Docker Compose (Recomendado)
Levanta la base de datos PostgreSQL 17 y la aplicación compilada en la red interna:
```bash
docker compose up --build -d
```
Para verificar que los servicios estén activos y saludables:
```bash
docker compose ps
```

#### Opción 2: Ejecución Local
1. Iniciar la base de datos PostgreSQL:
   ```bash
   docker compose up postgres -d
   ```
2. Ejecutar la aplicación Spring Boot:
   ```bash
   # Opción directa con el wrapper de Maven:
   ./mvnw spring-boot:run

   # O ejecutando el JAR con Java 21 o Java 25:
   java -jar target/backend-academico-0.0.12-SNAPSHOT.jar
   ```

---

### E. Cierre y Apagado Ordenado
Para detener el sistema asegurando que las conexiones activas concluyan ordenadamente sin pérdida de datos:
```bash
docker compose down
```
* **Fundamento**: La aplicación tiene configurado en `application.properties`:
  * `server.shutdown=graceful`
  * `spring.lifecycle.timeout-per-shutdown-phase=20s`
  Y en `compose.yaml`:
  * `stop_grace_period: 30s`
  Esto concede una ventana de 20 segundos a Tomcat y Spring para atender las peticiones HTTP en vuelo y finalizar las transacciones activas antes de que Docker envíe la señal `SIGKILL`.

---

## 2. Demostración de Respuestas HTTP

Las siguientes peticiones permiten comprobar el comportamiento del sistema desde la terminal utilizando `curl` (o mediante [requests.http](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/requests.http)).

### A. Éxito (HTTP 200 / 201)
1. **Obtener token CSRF y cookie de sesión (HTTP 200)**:
   ```bash
   curl -s -i -u docente:docente123 -c cookies.txt http://localhost:8080/api/v1/csrf
   ```
   *Respuesta esperada*: `HTTP/1.1 200 OK`, con el JSON `{"headerName":"X-CSRF-TOKEN","token":"..."}` y la cookie `JSESSIONID`.

2. **Creación exitosa de un alumno (HTTP 201)**:
   ```bash
   TOKEN=$(curl -s -u docente:docente123 -c cookies.txt http://localhost:8080/api/v1/csrf | grep -oP '(?<="token":")[^"]+')
   
   curl -s -i -u docente:docente123 -b cookies.txt \
     -H "Content-Type: application/json" \
     -H "X-CSRF-TOKEN: $TOKEN" \
     -X POST http://localhost:8080/api/v1/alumnos \
     -d '{"matricula":"A100","nombre":"Grace Hopper","correo":"grace@u.mx"}'
   ```
   *Respuesta esperada*:
   ```http
   HTTP/1.1 201 Created
   Location: /api/v1/alumnos/1
   Content-Type: application/json

   {"id":1,"matricula":"A100","nombre":"Grace Hopper","correo":"grace@u.mx","estatus":"ACTIVO"}
   ```

---

### B. Validación 400 (Bad Request)
Envío de una carga útil que viola las restricciones declarativas de validación (`@NotBlank`, `@Size`, `@Email`):
```bash
curl -s -i -u docente:docente123 -b cookies.txt \
  -H "Content-Type: application/json" \
  -H "X-CSRF-TOKEN: $TOKEN" \
  -X POST http://localhost:8080/api/v1/alumnos \
  -d '{"matricula":"","nombre":"A","correo":"correo-invalido"}'
```
*Respuesta esperada*:
```http
HTTP/1.1 400 Bad Request
Content-Type: application/problem+json

{
  "type": "urn:backend-academico:problema:DATOS_INVALIDOS",
  "title": "Bad Request",
  "status": 400,
  "detail": "Revisa los campos indicados",
  "codigo": "DATOS_INVALIDOS",
  "campos": [
    {"campo": "correo", "mensaje": "debe ser una dirección de correo electrónico con formato correcto"},
    {"campo": "nombre", "mensaje": "el tamaño debe estar entre 3 y 120"},
    {"campo": "matricula", "mensaje": "no debe estar vacío"}
  ]
}
```

---

### C. Ausencia 404 (Not Found)
Consulta de una entidad inexistente en la base de datos:
```bash
curl -s -i -u alumno:alumno123 http://localhost:8080/api/v1/alumnos/999
```
*Respuesta esperada*:
```http
HTTP/1.1 404 Not Found
Content-Type: application/problem+json

{
  "type": "urn:backend-academico:problema:ALUMNO_NO_ENCONTRADO",
  "title": "Not Found",
  "status": 404,
  "detail": "No existe el alumno con id 999",
  "codigo": "ALUMNO_NO_ENCONTRADO"
}
```

---

### D. Conflicto 409 (Conflict)
Intento de registrar un alumno con una matrícula que ya existe en el repositorio (violación de restricción única `uk_alumnos_matricula`):
```bash
curl -s -i -u docente:docente123 -b cookies.txt \
  -H "Content-Type: application/json" \
  -H "X-CSRF-TOKEN: $TOKEN" \
  -X POST http://localhost:8080/api/v1/alumnos \
  -d '{"matricula":"A100","nombre":"Grace Repetida","correo":"otra.grace@u.mx"}'
```
*Respuesta esperada*:
```http
HTTP/1.1 409 Conflict
Content-Type: application/problem+json

{
  "type": "urn:backend-academico:problema:MATRICULA_DUPLICADA",
  "title": "Conflict",
  "status": 409,
  "detail": "Ya existe un alumno con la matrícula A100",
  "codigo": "MATRICULA_DUPLICADA"
}
```

---

### E. Dos Rechazos de Seguridad de Causas Distintas

#### 1. Causa 1: Falta de Autenticación (Credenciales Ausentes) -> HTTP 401 Unauthorized
Petición a un endpoint protegido sin suministrar cabecera `Authorization`:
```bash
curl -s -i http://localhost:8080/api/v1/alumnos
```
*Respuesta esperada*:
```http
HTTP/1.1 401 Unauthorized
WWW-Authenticate: Basic realm="Realm"
```
*Causa*: El filtro de seguridad detecta que la solicitud es anónima y no provee credenciales HTTP Basic válidas.

#### 2. Causa 2: Falta de Token CSRF en Mutación Autenticada -> HTTP 403 Forbidden
Petición de escritura (`POST`) con credenciales válidas pero omitiendo el token de protección de origen CSRF:
```bash
curl -s -i -u docente:docente123 \
  -H "Content-Type: application/json" \
  -X POST http://localhost:8080/api/v1/alumnos \
  -d '{"matricula":"A101","nombre":"Ada Lovelace","correo":"ada@u.mx"}'
```
*Respuesta esperada*:
```http
HTTP/1.1 403 Forbidden
```
*Causa*: El usuario está autenticado, pero el filtro `CsrfFilter` rechaza la mutación porque no se incluyó el encabezado `X-CSRF-TOKEN` correspondiente a la sesión activa, mitigando ataques de falsificación de petición en sitios cruzados.

---

## 3. Falla Controlada de PostgreSQL y Comportamiento del Readiness Probe

El sistema utiliza Spring Boot Actuator para exponer probes de salud estándar de contenedores (`/actuator/health/readiness`). En `application.properties`, el grupo readiness está configurado con:
```properties
management.endpoint.health.group.readiness.include=readinessState,db
```

### A. Estado Normal (PostgreSQL Activo)
```bash
curl -s -i http://localhost:8080/actuator/health/readiness
```
*Respuesta*:
```http
HTTP/1.1 200 OK
Content-Type: application/vnd.spring-boot.actuator.v3+json

{"status":"UP"}
```

### B. Simulación de Falla Controlada
Se pausa el contenedor de PostgreSQL para simular una caída de base de datos o corte de red:
```bash
docker compose pause postgres
```
Al consultar de inmediato el endpoint de readiness:
```bash
curl -s -i http://localhost:8080/actuator/health/readiness
```
*Respuesta*:
```http
HTTP/1.1 503 Service Unavailable
Content-Type: application/vnd.spring-boot.actuator.v3+json

{"status":"DOWN"}
```

### C. Explicación Arquitectural
* **¿Qué ocurre internamente?**: El indicador `DataSourceHealthIndicator` intenta validar una conexión del pool HikariCP ejecutando una consulta de comprobación. Al estar PostgreSQL pausado, la conexión no responde o agota el tiempo de espera.
* **Efecto en el orquestador (Kubernetes / Docker Swarm / Balanceador)**: Al recibir `503 Service Unavailable`, el orquestador determina que la aplicación **no está lista para recibir tráfico de negocio** (*readiness probe failed*). En consecuencia, retira automáticamente la instancia del conjunto de endpoints del balanceador o Service.
* **Diferencia con Liveness**: El contenedor de la aplicación **no es reiniciado** (el liveness probe sigue activo si la JVM funciona); únicamente se evita que los clientes reciban errores 500 mientras se resuelve el problema de la base de datos.
* **Recuperación**:
  ```bash
  docker compose unpause postgres
  ```
  Al reanudar la base de datos, el siguiente probe verifica la conexión y el endpoint retorna nuevamente `200 OK` (`UP`), reincorporando automáticamente la instancia al tráfico.

---

## 4. Decisión Argumentada sobre la Caché

En [CacheConfig.java](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/src/main/java/mx/edu/backendacademico/config/CacheConfig.java) y [AlumnoService.java](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/src/main/java/mx/edu/backendacademico/service/AlumnoService.java) se implementó y optimizó el esquema de almacenamiento en caché bajo las siguientes decisiones técnicas:

1. **Gestor de Caché en Memoria Local vs Distribuida**:
   * *Configuración actual*: Se emplea `ConcurrentMapCacheManager` envuelto en `TransactionAwareCacheManagerProxy`.
   * *Argumento*: Para pruebas y despliegues mononodo de laboratorio, `ConcurrentMap` en heap de JVM es óptimo por latencia cero de red. Sin embargo, en un entorno de producción con múltiples réplicas detrás de un balanceador, una caché puramente local genera lecturas inconsistentes, pues la invalidación en una réplica no afecta a las demás. La recomendación arquitectural para escalamiento horizontal es adoptar un almacén distribuido como **Redis** con invalidación coordinada.
2. **Ausencia de TTL y Límite de Tamaño**:
   * *Problema*: `ConcurrentMap` no tiene desalojo por antigüedad ni límite de memoria. Con miles de consultas únicas, el heap crecería indefinidamente.
   * *Decisión*: Es mandatorio en producción definir un tamaño máximo y un tiempo de expiración (p. ej. mediante Caffeine Cache o Redis TTL).
3. **Optimización de la Granularidad del Desalojo (*Selective Eviction*)**:
   * *Implementación anterior*: `@CacheEvict(cacheNames = {"alumnos", "alumnosLista"}, allEntries = true)` en todas las mutaciones.
   * *Mejora implementada*:
     * En `crear(...)`: Se desaloja únicamente `alumnosLista`. Los alumnos individuales en `alumnos` se conservan intactos, evitando invalidaciones globales innecesarias (*cache thrashing*).
     * En `actualizar(...)` y `eliminar(...)`: Se desaloja selectivamente la entrada específica modificada (`alumnos`, `alumnosMatricula`) y la lista general `alumnosLista`.
4. **Sincronización con Transacciones de Base de Datos**:
   * El uso de `TransactionAwareCacheManagerProxy` garantiza que las entradas no se inserten ni desalojen de la caché si la transacción de base de datos hace `rollback`, evitando corrupción de estado en memoria.

---

## 5. Mejora de Acceso por Propietario

Anteriormente, el acceso a `/api/v1/alumnos/{id}` permitía que cualquier usuario autenticado con rol `ALUMNO` consultara el registro de cualquier otro alumno conociendo su ID numérico.

Se implementó una doble mejora en [AlumnoController.java](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/src/main/java/mx/edu/backendacademico/controller/AlumnoController.java) y [SecurityConfig.java](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/src/main/java/mx/edu/backendacademico/config/SecurityConfig.java):

### A. Operación Segura "Mi Expediente"
* **Endpoint**: `GET /api/v1/alumnos/mi-expediente`
* **Identidad Segura**: Inyecta `java.security.Principal principal` directamente del contexto de seguridad.
* **Mitigación de Parámetros Arbitrarios**: No acepta `@RequestParam`, `@PathVariable` ni encabezados de identidad. El cliente no puede suplantar la identidad de otro usuario.
  ```bash
  curl -s -i -u alumno:alumno123 http://localhost:8080/api/v1/alumnos/mi-expediente
  ```

### B. Regla de Acceso por Objeto en `GET /api/v1/alumnos/{id}`
Para consultas directas por ID, se aplica la regla:
$$\text{AccesoConcedido} \iff \text{esPropietario}(principal, alumno) \lor \text{esAdministrador}(principal)$$
* **Propietario (`alumno` consultando su propio ID)**: `200 OK`.
  ```bash
  curl -s -i -u alumno:alumno123 http://localhost:8080/api/v1/alumnos/1
  ```
* **Usuario ajeno (`alumno2` intentando consultar el ID de `alumno`)**: `403 Forbidden` (`ACCESO_DENEGADO`).
  ```bash
  curl -s -i -u alumno2:alumno123 http://localhost:8080/api/v1/alumnos/1
  ```
* **Administrador (`admin` consultando cualquier expediente)**: `200 OK`.
  ```bash
  curl -s -i -u admin:admin123 http://localhost:8080/api/v1/alumnos/1
  ```
