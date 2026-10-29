# Explicación reto U06

Se agregó una regla declarativa de validación a la matrícula en el DTO de creación y una prueba HTTP para verificar que las matrículas con espacios internos son rechazadas en la frontera con el código de error `400 Bad Request`.

## 1. Regla declarativa en la frontera (`CrearAlumnoRequest.java`)

En `src/main/java/mx/edu/backendacademico/dto/CrearAlumnoRequest.java` se incorporó la anotación `@Pattern` junto a los límites existentes (`@NotBlank` y `@Size(max = 30)`):

```java
public record CrearAlumnoRequest(
        @NotBlank @Size(max = 30) @Pattern(regexp = "^\\S+$", message = "No debe contener espacios en blanco") String matricula,
        @NotBlank @Size(min = 3, max = 120) String nombre,
        @NotBlank @Email @Size(max = 160) String correo
) {}
```

- **Regla declarativa:** `^\S+$` exige que la matrícula consista exclusivamente en caracteres sin espacios en blanco (`\S`), rechazando cualquier espacio interno (o espacio en general).
- **Límites preservados:** Se conservan `@NotBlank` y `@Size(max = 30)`.
- **Códigos de error:** No se alteran los códigos publicados; ante una violación de validación, Spring dispara `MethodArgumentNotValidException` que [`GlobalExceptionHandler`](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/src/main/java/mx/edu/backendacademico/exception/GlobalExceptionHandler.java#L28-L38) transforma en `400 Bad Request` con código `DATOS_INVALIDOS`.

## 2. Prueba HTTP (`AlumnoControllerTest.java`)

Se implementó una prueba HTTP en `src/test/java/mx/edu/backendacademico/controller/AlumnoControllerTest.java` utilizando `MockMvc`:

```java
@Test
void rechazaMatriculaConEspaciosInternos() throws Exception {
    mockMvc.perform(post("/api/v1/alumnos")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {
                              "matricula": "A 001",
                              "nombre": "Ada Lovelace",
                              "correo": "ada@universidad.mx"
                            }
                            """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
            .andExpect(jsonPath("$.campos[?(@.campo == 'matricula')]").exists());
}
```

La prueba envía un JSON con `"matricula": "A 001"`, comprobando que la frontera responde `400 Bad Request` con el `ProblemDetail` esperado y señala el campo `matricula`.

## 3. Petición en `requests.http`

Se añadió la petición correspondiente en `requests.http`:

```http
### Matrícula inválida con espacios internos: 400
POST {{baseUrl}}/alumnos
Content-Type: application/json

{"matricula":"A 001","nombre":"Ada Lovelace","correo":"ada@universidad.mx"}
```

## 4. Frontera vs Dominio

### ¿Qué entradas rechaza la frontera?
La **frontera** (representada por el controlador HTTP y el DTO [`CrearAlumnoRequest`](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/src/main/java/mx/edu/backendacademico/dto/CrearAlumnoRequest.java#L9-L13) con Jakarta Bean Validation) valida los datos entrantes de la petición HTTP antes de interactuar con el servicio o el dominio, rechazando:
- Valores nulos, vacíos o compuestos únicamente por espacios (`@NotBlank`).
- Valores que exceden el límite de 30 caracteres (`@Size(max = 30)`).
- Valores que contienen espacios internos o espacios en blanco (`@Pattern(regexp = "^\\S+$")`).

Al rechazar estas entradas, devuelve inmediatamente una respuesta `400 Bad Request` con formato RFC 7807/9457 (`ProblemDetail`) y código `DATOS_INVALIDOS`.

### ¿Qué representación canónica guarda el dominio?
El **dominio** (representado por el record [`Alumno`](file:///home/brian/Documentos/LCC%207mo/Desarrollo%20Web/U04/inicio/src/main/java/mx/edu/backendacademico/domain/Alumno.java#L6-L29)) protege sus invariantes de negocio independientemente del transporte HTTP mediante su constructor compacto:
```java
matricula = texto(matricula, 30, "matrícula").toUpperCase(Locale.ROOT);
```
- Realiza una **normalización canónica**: elimina espacios al inicio y al final (`valor.strip()`) y transforma todas las letras a mayúsculas (`.toUpperCase(Locale.ROOT)`).
- De esta manera, si la frontera admite una matrícula como `"a001"`, el dominio almacena la representación canónica `"A001"`.
- Adicionalmente, el dominio garantiza que la matrícula no sea nula, no esté en blanco y no sobrepase los 30 caracteres (lanzando `IllegalArgumentException` si se violara directamente en la capa de negocio).

Nota: El repositorio se encuentra en la rama `retoU6` correspondiente al reto de la unidad 06.
