package mx.edu.backendacademico.service;

import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.exception.OperacionAcademicaException;
import mx.edu.backendacademico.repository.AlumnoRepository;
import mx.edu.backendacademico.repository.jpa.InscripcionRepository;
import mx.edu.backendacademico.repository.jpa.MateriaEntity;
import mx.edu.backendacademico.repository.jpa.MateriaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class InscripcionServiceConcurrencyTest {

    @Autowired
    private InscripcionService inscripcionService;

    @Autowired
    private AlumnoRepository alumnoRepository;

    @Autowired
    private MateriaRepository materiaRepository;

    @Autowired
    private InscripcionRepository inscripcionRepository;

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
}
