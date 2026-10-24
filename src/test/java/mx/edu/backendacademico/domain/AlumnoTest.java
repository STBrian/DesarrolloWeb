package mx.edu.backendacademico.domain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import mx.edu.backendacademico.exception.MatriculaDuplicadaException;
import mx.edu.backendacademico.repository.AlumnoRepositoryEnMemoria;
import org.junit.jupiter.api.Test;

class AlumnoTest {
    @Test void bajaConservaIdentidadSinModificarElOriginal() {
        var alumno = new Alumno(1L, " a001 ", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO);
        var baja = alumno.darDeBaja();
        // Comprueba tanto el resultado como la ausencia de efectos laterales.
        assertEquals("A001", baja.matricula());
        assertEquals(alumno.id(), baja.id());
        assertEquals(EstatusAlumno.BAJA, baja.estatus());
        assertEquals(EstatusAlumno.ACTIVO, alumno.estatus());
    }

    @Test void rechazaMatriculaVacia() {
        assertThrows(IllegalArgumentException.class, () ->
                new Alumno(null, " ", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));
    }

    @Test void materiaRechazaCreditosNoPositivos() {
        assertThrows(IllegalArgumentException.class, () -> new Materia(null, "M1", "Análisis", 0));
    }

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
}