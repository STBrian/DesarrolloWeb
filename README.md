# Explicación reto U09
## 1. Comprobaciones agregadas para el reto

### A. Creación HTTP con 201 y Location correcto
En `src/test/java/mx/edu/backendacademico/controller/AlumnoControllerTest.java`:

```java
@Test void creacionDevuelve201YLocationCorrecto() throws Exception {
    when(service.crear("A1", "Ada", "ada@u.mx"))
            .thenReturn(new Alumno(1L, "A1", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));

    mvc.perform(post("/api/v1/alumnos")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"matricula\":\"A1\",\"nombre\":\"Ada\",\"correo\":\"ada@u.mx\"}"))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/api/v1/alumnos/1"))
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.matricula").value("A1"));
}
```

### B. Violación real de unicidad en PostgreSQL
En `src/test/java/mx/edu/backendacademico/repository/PostgresIntegrationTest.java`:

```java
@Test void violacionRealDeUnicidadEnPostgresql() {
    var a1 = new AlumnoEntity(new Alumno(null, "U09_DUP", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));
    alumnos.saveAndFlush(a1);

    var a2 = new AlumnoEntity(new Alumno(null, "U09_DUP", "Ada Duplicada", "otra@u.mx", EstatusAlumno.ACTIVO));
    var ex = assertThrows(DataIntegrityViolationException.class, () -> alumnos.saveAndFlush(a2));

    // Comprueba que la causa raíz proviene de la violación de la restricción uk_alumnos_matricula en PostgreSQL
    assertTrue(ex.getMessage().contains("uk_alumnos_matricula") ||
            (ex.getCause() instanceof org.hibernate.exception.ConstraintViolationException cve &&
                    "uk_alumnos_matricula".equalsIgnoreCase(cve.getConstraintName())));
}
```

---

## 2. Demostración de fallas temporales por la razón esperada

### Falla temporal 1: Contrato HTTP en `AlumnoController.java`
Se modificó temporalmente `AlumnoController.crear` para devolver `200 OK` en lugar de `201 Created`:
```java
// Modificación temporal:
return ResponseEntity.ok(AlumnoMapper.toResponse(creado));
```
Al ejecutar `mvn test -Dtest=AlumnoControllerTest`, el test falló exactamente por la discrepancia en el protocolo HTTP:
```text
[ERROR] Failures: 
[ERROR]   AlumnoControllerTest.creacionDevuelve201YLocationCorrecto:41 Status expected:<201> but was:<200>
```
Se restauró la implementación a `ResponseEntity.created(URI.create("/api/v1/alumnos/" + creado.id()))...` y el test volvió a pasar exitosamente.

### Falla temporal 2: Restricción de base de datos en `V1__crear_alumnos.sql`
Se comentó temporalmente la restricción única en la migración Flyway:
```sql
-- CONSTRAINT uk_alumnos_matricula UNIQUE (matricula),
```
Al ejecutar `mvn test -Dtest=PostgresIntegrationTest`, PostgreSQL permitió la inserción de ambas tuplas con la matrícula duplicada `"U09_DUP"`, fallando la prueba porque no se arrojó la excepción esperada:
```text
[ERROR] Failures: 
[ERROR]   PostgresIntegrationTest.violacionRealDeUnicidadEnPostgresql:55 Expected org.springframework.dao.DataIntegrityViolationException to be thrown, but nothing was thrown.
```
Se restauró la restricción `CONSTRAINT uk_alumnos_matricula UNIQUE (matricula)` en el archivo SQL y el test volvió a pasar confirmando que PostgreSQL aplica el constraint (`SQLState: 23505`).

---

## 3. ¿Por qué ambas pruebas detectan problemas distintos?

Ambas pruebas operan en límites y niveles de abstracción totalmente desacoplados:

1. **La prueba HTTP (`AlumnoControllerTest`) detecta fallas en el contrato de comunicación REST:**
   - Verifica el cumplimiento del protocolo HTTP (RFC 9110): status `201 Created` y la presencia del encabezado `Location` que informa al cliente la URI canónica del nuevo recurso (`/api/v1/alumnos/{id}`).
   - Esta prueba corre con un servicio mockeado (`@MockitoBean`); **no tiene conocimiento alguno de base de datos ni de SQL**. Si la base de datos perdiera todas sus restricciones de unicidad o dejara de funcionar, esta prueba seguiría pasando sin inmutarse siempre que el controlador cumpla el protocolo HTTP.

2. **La prueba de integración con PostgreSQL (`PostgresIntegrationTest`) detecta fallas en la integridad física relacional:**
   - Verifica que el motor relacional de PostgreSQL aplique el índice único (`uk_alumnos_matricula`) a nivel de motor de almacenamiento.
   - Las comprobaciones en Java (como un `if (existePorMatricula)`) son susceptibles a condiciones de carrera concurrentes (*race conditions*) o inserciones directas fuera de la API; la restricción única en PostgreSQL es la **última línea de defensa de la integridad de los datos**. Si se omite la restricción en la migración SQL, la prueba de PostgreSQL falla inmediatamente.

En conclusión: la prueba HTTP protege contra roturas en la **interfaz con los clientes externos**, mientras que la prueba en PostgreSQL protege contra la **corrupción de datos en el almacenamiento persistente**.

Nota: El repositorio se encuentra en la rama `retoU9` correspondiente al reto de la unidad 09.
