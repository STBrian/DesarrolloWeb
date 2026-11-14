# Explicación reto U08

Se implementó una prueba de concurrencia que verifica la exclusión mutua durante la admisión e inscripción de alumnos utilizando el bean real de `InscripcionService`, coordinando dos tareas mediante un `CountDownLatch` para competir por una materia con un solo lugar disponible (`cupo = 1`).

## 1. Implementación de la prueba (`InscripcionServiceConcurrencyTest.java`)

En `src/test/java/mx/edu/backendacademico/service/InscripcionServiceConcurrencyTest.java`:

```java
@Test
void dosAlumnosCompitiendoPorUnSoloLugarPersisteUnaYRechazaOtraPorCupo() throws Exception {
    String sufijo = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    // 1. Prepara una materia con un solo lugar
    var materia = materiaRepository.save(new MateriaEntity("MAT-" + sufijo, "Materia Cupo 1", 4, 1));
    Long materiaId = materia.getId();

    // 2. Prepara dos alumnos distintos
    var alumno1 = alumnoRepository.guardar(new Alumno(null, "ALU1-" + sufijo, "Alumno Uno", "uno." + sufijo + "@u.mx", EstatusAlumno.ACTIVO));
    var alumno2 = alumnoRepository.guardar(new Alumno(null, "ALU2-" + sufijo, "Alumno Dos", "dos." + sufijo + "@u.mx", EstatusAlumno.ACTIVO));

    var latch = new CountDownLatch(2);
    var inscripcionesExitosas = new AtomicInteger(0);
    var rechazosSinCupo = new AtomicInteger(0);

    Callable<Void> tarea1 = () -> {
        latch.countDown();
        latch.await();
        try {
            inscripcionService.inscribir(alumno1.id(), materiaId);
            inscripcionesExitosas.incrementAndGet();
        } catch (OperacionAcademicaException ex) {
            if ("SIN_CUPO".equals(ex.getCodigo())) {
                rechazosSinCupo.incrementAndGet();
            } else {
                throw ex;
            }
        }
        return null;
    };

    Callable<Void> tarea2 = () -> {
        latch.countDown();
        latch.await();
        try {
            inscripcionService.inscribir(alumno2.id(), materiaId);
            inscripcionesExitosas.incrementAndGet();
        } catch (OperacionAcademicaException ex) {
            if ("SIN_CUPO".equals(ex.getCodigo())) {
                rechazosSinCupo.incrementAndGet();
            } else {
                throw ex;
            }
        }
        return null;
    };

    try (var executor = Executors.newFixedThreadPool(2)) {
        Future<Void> fut1 = executor.submit(tarea1);
        Future<Void> fut2 = executor.submit(tarea2);

        fut1.get();
        fut2.get();
    }

    // Debe persistirse una inscripción y rechazarse la otra por cupo
    assertEquals(1, inscripcionesExitosas.get(), "Exactamente una inscripción debe tener éxito");
    assertEquals(1, rechazosSinCupo.get(), "Exactamente una inscripción debe ser rechazada por SIN_CUPO");
    assertEquals(1, inscripcionRepository.countByMateriaId(materiaId), "El total de inscripciones en la base de datos debe ser exactamente 1");
}
```

### Resultados verificados:
- Se persisti exactamente **1 inscripción exitosa** (`inscripcionesExitosas == 1`).
- Se rechazó la otra petición con `OperacionAcademicaException` con código `"SIN_CUPO"` (`rechazosSinCupo == 1`).
- La base de datos registra exactamente **1 fila** en la tabla `inscripciones` para esa materia (`countByMateriaId(materiaId) == 1`).

---

## 2. ¿Dónde esperan los hilos?

Existen dos fases de espera bien diferenciadas en la ejecución:

1. **Espera en Java (Coordinación de inicio):**
   - Ambos hilos invocan `latch.countDown()` y `latch.await()`.
   - Aquí los hilos esperan en memoria de la JVM hasta que el contador del `CountDownLatch` llega a 0, permitiendo que ambas tareas invoquen `inscripcionService.inscribir(...)` prácticamente en el mismo instante.

2. **Espera en PostgreSQL (Exclusión mutua y serialización de la sección crítica):**
   - Dentro del método `@Transactional` de `InscripcionService`, lo primero que hace cada transacción es:
     ```java
     var materia = materias.bloquearPorId(materiaId) ...
     ```
     que se traduce a nivel SQL en:
     ```sql
     SELECT m.* FROM materias m WHERE m.id = ? FOR UPDATE;
     ```
   - El primer hilo en alcanzar el motor de base de datos adquiere el **bloqueo exclusivo a nivel de fila (*row-level exclusive lock*)** en la tupla correspondiente de la tabla `materias`.
   - El segundo hilo **no se bloquea en Java ni en un monitor de la JVM**, sino que el driver JDBC de PostgreSQL suspende la llamada en un socket esperando la respuesta del servidor de base de datos. En PostgreSQL, este segundo proceso entra en estado `waiting = true` esperando la liberación del candado en la fila (`tuple lock`).
   - El segundo hilo se desbloquea únicamente cuando la primera transacción ejecuta `COMMIT` (o `ROLLBACK`). En ese instante, adquiere el bloqueo, ejecuta la consulta `inscripciones.countByMateriaId(...)`, observa que el cupo ya fue cubierto (`count >= materia.getCupo()`) y lanza `OperacionAcademicaException("SIN_CUPO")`.

---

## 3. ¿Qué evidencia distingue la exclusión en PostgreSQL de un bloqueo local de Java?

| Criterio | Bloqueo Local de Java (`synchronized` / `ReentrantLock`) | Exclusión en PostgreSQL (`PESSIMISTIC_WRITE` / `FOR UPDATE`) |
| :--- | :--- | :--- |
| **Punto de Bloqueo** | La JVM (un monitor de objeto Java). El hilo cambia a estado `BLOCKED` / `WAITING` sobre un monitor interno de la JVM. | El motor PostgreSQL (`pg_locks`). El hilo de Java permanece en estado `SOCKET READ` / `RUNNABLE` en la JVM, esperando respuesta por red/socket del socket de PostgreSQL. |
| **Visibilidad en catálogo de BD** | Ninguna. La base de datos no tiene conocimiento de locks en memoria de Java. | Observable directamente en PostgreSQL consultando `pg_locks` y `pg_stat_activity` (bloqueo sobre `relation = 'materias'`, tipo `tuple/transactionid`, con `granted = false` para el hilo bloqueado). |
| **Sentencia SQL generada** | No modifica la consulta SQL; se emite un `SELECT` simple sin cláusula de bloqueo. | Hibernate genera explícitamente: <br> `SELECT ... FROM materias WHERE id = ? FOR UPDATE` |
| **Escalabilidad horizontal (múltiples nodos/instancias)** | **Falla:** Si la aplicación se despliega en 2 o más instancias, cada JVM tiene su propio monitor local y ocurriría sobreinscripción (*overselling*). | **Funciona:** Al residir el bloqueo en la fila de la base de datos compartida, la exclusión mutua se garantiza incluso entre diferentes procesos, contenedores o servidores de aplicación independientes. |

Nota: El repositorio se encuentra en la rama `retoU8` correspondiente al reto de la unidad 08.
