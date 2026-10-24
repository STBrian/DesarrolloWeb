package mx.edu.backendacademico.domain;

import static org.junit.jupiter.api.Assertions.*;

import mx.edu.backendacademico.controller.AlumnoController;
import mx.edu.backendacademico.repository.AlumnoRepositoryEnMemoria;
import mx.edu.backendacademico.service.AlumnoService;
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

    @Test void filtrarPorEstatusConservaContratoYNoModificaElRepositorio() {
        var repositorio = new AlumnoRepositoryEnMemoria();
        var activo = repositorio.guardar(new Alumno(null, "A001", "Ada Lovelace", "ada@universidad.mx", EstatusAlumno.ACTIVO));
        var baja = repositorio.guardar(new Alumno(null, "A002", "Alan Turing", "alan@universidad.mx", EstatusAlumno.BAJA));
        var instantaneaInicial = repositorio.buscarTodos();

        var service = new AlumnoService(repositorio);
        var controller = new AlumnoController(service);

        var sinFiltro = controller.listar(null);
        var soloActivos = controller.listar(EstatusAlumno.ACTIVO);
        var soloBajas = controller.listar(EstatusAlumno.BAJA);

        // 1. Sin filtro conserva el contrato devolviendo toda la colección.
        assertEquals(2, sinFiltro.size());
        // 2. Filtro ACTIVO devuelve únicamente los alumnos activos.
        assertEquals(1, soloActivos.size());
        assertEquals(activo.id(), soloActivos.getFirst().id());
        assertEquals(EstatusAlumno.ACTIVO, soloActivos.getFirst().estatus());
        // 3. Filtro BAJA devuelve únicamente los alumnos dados de baja.
        assertEquals(1, soloBajas.size());
        assertEquals(baja.id(), soloBajas.getFirst().id());
        assertEquals(EstatusAlumno.BAJA, soloBajas.getFirst().estatus());
        // 4. Consultar y filtrar con Stream no modifica el contenido del repositorio.
        assertEquals(instantaneaInicial, repositorio.buscarTodos());
    }
}