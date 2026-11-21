package mx.edu.backendacademico.repository;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import mx.edu.backendacademico.domain.*;
import mx.edu.backendacademico.exception.IdempotenciaConflictoException;
import mx.edu.backendacademico.exception.OperacionAcademicaException;
import mx.edu.backendacademico.repository.jpa.*;
import mx.edu.backendacademico.service.AlumnoService;
import mx.edu.backendacademico.service.InscripcionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class PostgresIntegrationTest {
    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        // Un puerto efímero impide depender de una base compartida de tu equipo.
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired AlumnoSpringDataRepository alumnos;
    @Autowired MateriaRepository materias;
    @Autowired InscripcionRepository inscripciones;
    @Autowired InscripcionService servicio;
    @Autowired SolicitudIdempotenciaRepository idempotencias;
    @Autowired AlumnoService alumnoService;

    @Test void noSobrepasaElCupoNiRepiteUnaInscripcion() {
        var a = alumnos.saveAndFlush(new AlumnoEntity(new Alumno(null, "P1", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO)));
        var b = alumnos.saveAndFlush(new AlumnoEntity(new Alumno(null, "P2", "Emmy", "emmy@u.mx", EstatusAlumno.ACTIVO)));
        var materia = materias.saveAndFlush(new MateriaEntity("P101", "Pruebas", 4, 1));
        servicio.inscribir(a.getId(), materia.getId());
        var repetida = assertThrows(OperacionAcademicaException.class, () -> servicio.inscribir(a.getId(), materia.getId()));
        assertEquals("INSCRIPCION_DUPLICADA", repetida.getCodigo());
        var llena = assertThrows(OperacionAcademicaException.class, () -> servicio.inscribir(b.getId(), materia.getId()));
        assertEquals("SIN_CUPO", llena.getCodigo());
        // Las llamadas anteriores pasaron por el proxy real y terminaron su transacción.
        assertEquals(1, inscripciones.countByMateriaId(materia.getId()));
    }

    @Test void solicitudesSimultaneasConMismaClave() throws Exception {
        String clave = "IDEM-" + UUID.randomUUID();
        String matricula = "U11_SIM_1";
        int hilos = 2;
        var inicio = new CountDownLatch(1);
        var fin = new CountDownLatch(hilos);
        var resultados = new CopyOnWriteArrayList<Alumno>();
        var errores = new CopyOnWriteArrayList<Throwable>();
        var pool = Executors.newFixedThreadPool(hilos);

        for (int i = 0; i < hilos; i++) {
            pool.submit(() -> {
                try {
                    inicio.await();
                    var alumno = alumnoService.crearConIdempotencia(clave, matricula, "Ada Lovelace", "ada.sim@u.mx");
                    resultados.add(alumno);
                } catch (Throwable t) {
                    errores.add(t);
                } finally {
                    fin.countDown();
                }
            });
        }

        inicio.countDown();
        assertTrue(fin.await(5, TimeUnit.SECONDS), "Las solicitudes no terminaron a tiempo");
        pool.shutdown();

        // 1. Ningún hilo debe fallar
        assertTrue(errores.isEmpty(), "Ocurrieron errores concurrentes: " + errores);
        // 2. Ambos hilos reciben respuesta
        assertEquals(2, resultados.size());
        // 3. Ambos hilos reciben exactamente el mismo alumno persistido
        assertEquals(resultados.get(0).id(), resultados.get(1).id());
        assertEquals(matricula, resultados.get(0).matricula());
        // 4. En PostgreSQL existe exactamente un registro en alumnos
        assertEquals(1, alumnos.findAll().stream().filter(al -> al.toDomain().matricula().equals(matricula)).count());
        // 5. En PostgreSQL existe exactamente un registro en solicitudes_idempotencia
        assertTrue(idempotencias.findById(clave).isPresent());
    }

    @Test void solicitudesConMismaClaveYDistintoContenido() {
        String clave = "IDEM-DIFF-" + UUID.randomUUID();

        // Primera solicitud crea exitosamente
        var primero = alumnoService.crearConIdempotencia(clave, "U11_DIF_1", "Ada", "ada@u.mx");
        assertNotNull(primero.id());

        // Segunda solicitud con la misma clave pero contenido diferente (distinto nombre y matrícula)
        var ex = assertThrows(IdempotenciaConflictoException.class, () ->
                alumnoService.crearConIdempotencia(clave, "U11_DIF_2", "Ada Diferente", "otra@u.mx"));

        assertTrue(ex.getMessage().contains(clave));
        // En la base de datos no debe existir el alumno rechazado
        assertFalse(alumnos.existsByMatriculaIgnoreCase("U11_DIF_2"));
    }
}