package mx.edu.backendacademico.service;

import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.exception.MatriculaDuplicadaException;
import mx.edu.backendacademico.repository.AlumnoRepository;
import mx.edu.backendacademico.repository.jpa.SolicitudIdempotenciaEntity;
import mx.edu.backendacademico.repository.jpa.SolicitudIdempotenciaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class TransaccionIdempotente {
    private final AlumnoRepository alumnoRepository;
    private final SolicitudIdempotenciaRepository idempotenciaRepository;

    public TransaccionIdempotente(AlumnoRepository alumnoRepository,
                                  SolicitudIdempotenciaRepository idempotenciaRepository) {
        this.alumnoRepository = alumnoRepository;
        this.idempotenciaRepository = idempotenciaRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Alumno ejecutar(String clave, String huella, String matricula, String nombre, String correo) {
        if (alumnoRepository.existePorMatricula(matricula)) {
            throw new MatriculaDuplicadaException(matricula);
        }
        var nuevo = alumnoRepository.guardar(new Alumno(null, matricula, nombre, correo, EstatusAlumno.ACTIVO));
        idempotenciaRepository.saveAndFlush(new SolicitudIdempotenciaEntity(clave, huella, nuevo.id()));
        return nuevo;
    }
}
