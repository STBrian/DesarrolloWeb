# Explicación reto U04

Se agregó una prueba de concurrencia en `src/test/java/mx/edu/backendacademico/domain/AlumnoTest.java` que coordina dos tareas Java mediante un `CountDownLatch` para intentar guardar la misma matrícula (`"A001"`) al mismo tiempo en `AlumnoRepositoryEnMemoria`:

```java
@Test void guardarMismaMatriculaConcurrentementeProduceUnRegistroYUnConflicto() throws Exception {
    var repositorio = new AlumnoRepositoryEnMemoria();
    var latch = new CountDownLatch(2);

    Callable<Boolean> tarea = () -> {
        latch.countDown();
        latch.await();
        try {
            repositorio.guardar(new Alumno(null, "A001", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));
            return true;
        } catch (MatriculaDuplicadaException e) {
            return false;
        }
    };

    boolean exito1;
    boolean exito2;
    try (var ejecutor = Executors.newFixedThreadPool(2)) {
        Future<Boolean> futuro1 = ejecutor.submit(tarea);
        Future<Boolean> futuro2 = ejecutor.submit(tarea);
        // Espera determinista a la finalización de ambas tareas sin pausas arbitrarias.
        exito1 = futuro1.get();
        exito2 = futuro2.get();
    }

    int registros = (exito1 ? 1 : 0) + (exito2 ? 1 : 0);
    int conflictos = (!exito1 ? 1 : 0) + (!exito2 ? 1 : 0);
    var almacenados = repositorio.buscarTodos();

    assertEquals(1, registros);
    assertEquals(1, conflictos);
    assertEquals(1, almacenados.size());
    assertEquals("A001", almacenados.getFirst().matricula());
}
```

## Coordinación y espera sin pausas arbitrarias
- Ambas tareas invocan `latch.countDown()` y luego `latch.await()` sobre un `CountDownLatch(2)` para alinearse antes de ejecutar `repositorio.guardar(...)`.
- La finalización se espera de forma determinista con `futuro1.get()` y `futuro2.get()` dentro de un bloque `try-with-resources` del `ExecutorService`, sin usar `Thread.sleep(...)` ni pausas arbitrarias.
- La evidencia comprueba que ocurre exactamente **un registro exitoso** (`registros == 1` y `almacenados.size() == 1`) y exactamente **un conflicto** (`conflictos == 1` por `MatriculaDuplicadaException`).

## ¿Por qué un contador atómico aislado no demostraría esa propiedad?
Un contador atómico aislado (como `AtomicLong` para la secuencia de IDs o `AtomicInteger` por sí solo) únicamente garantiza que las operaciones individuales de lectura-incremento sobre ese número sean atómicas. Sin embargo, proteger la unicidad de matrícula en `guardar(...)` es una **operación compuesta (comprobar y luego escribir / *check-then-act*)** sobre el estado compartido `datos`:
1. Verificar que ningún alumno almacenado tenga ya la misma matrícula.
2. Asignar el identificador secuencial.
3. Insertar el nuevo registro en el `Map`.

Si solo existiera un contador atómico aislado sin un mismo monitor (`synchronized`) que abarque toda la sección crítica, dos hilos podrían superar simultáneamente la comprobación de duplicados, obtener dos IDs distintos válidos del contador atómico (`1` y `2`) e insertar ambos registros con la misma matrícula (además de corromper el `LinkedHashMap` no sincronizado). Por tanto, un contador atómico aislado solo probaría incrementos numéricos sin pérdida, pero no la invariante de unicidad ni la exclusión mutua entre validación y escritura.

## Alcance de la prueba con dos hilos
El resultado exitoso de esta prueba con dos hilos **no debe generalizarse a todos los posibles entrelazados (*interleavings*)**:
- Una ejecución concurrente con dos hilos y un `CountDownLatch` solo explora el entrelazado particular que el planificador del sistema operativo y la JVM produjeron en esa corrida.
- Observar un registro y un conflicto en una prueba de dos hilos aporta evidencia empírica bajo ese escenario concreto, pero no constituye una demostración exhaustiva para cualquier número de hilos, cualquier planificación de CPU o combinaciones con otras operaciones concurrentes del sistema.

Nota: El repositorio se encuentra en la rama `retoU4` correspondiente al reto de la unidad 04.
