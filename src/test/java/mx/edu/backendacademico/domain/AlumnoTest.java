package mx.edu.backendacademico.domain;

import static org.junit.jupiter.api.Assertions.*;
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

    @Test void altaConservaIdentidadSinModificarElOriginal() {
        var alumno = new Alumno(1L, " a001 ", "Ada", "ada@u.mx", EstatusAlumno.BAJA);
        var alta = alumno.reactivar();

        assertEquals("A001", alta.matricula());
        assertEquals(alumno.id(), alta.id());
        assertEquals(EstatusAlumno.ACTIVO, alta.estatus());
        assertEquals(EstatusAlumno.BAJA, alumno.estatus());
        assertNotSame(alumno, alta);
    }

    @Test void rechazaMatriculaVacia() {
        assertThrows(IllegalArgumentException.class, () ->
                new Alumno(null, " ", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));
    }

    @Test void materiaRechazaCreditosNoPositivos() {
        assertThrows(IllegalArgumentException.class, () -> new Materia(null, "M1", "Análisis", 0));
    }

    @Test void compararIdYCorreo() {
        var alumno1 = new Alumno(
                1L, "A001", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO
        );

        var alumno2 = new Alumno(
                1L, "A001", "Ada", "ada.nuevo@u.mx", EstatusAlumno.ACTIVO
        );

        // Debería retornar que son diferentes aunque tengan el mismo ID
        assertNotEquals(alumno1, alumno2);
    }
}