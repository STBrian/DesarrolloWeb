package mx.edu.backendacademico.service;

// Coordina los casos de uso y conserva las reglas fuera del transporte HTTP.

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;
import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.exception.AlumnoNoEncontradoException;
import mx.edu.backendacademico.exception.IdempotenciaConflictoException;
import mx.edu.backendacademico.exception.MatriculaDuplicadaException;
import mx.edu.backendacademico.repository.AlumnoRepository;
import mx.edu.backendacademico.repository.jpa.SolicitudIdempotenciaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AlumnoService {
    private final AlumnoRepository repository;
    private final SolicitudIdempotenciaRepository idempotencias;
    private final TransaccionIdempotente transaccionIdempotente;

    @Autowired
    public AlumnoService(AlumnoRepository repository,
                         SolicitudIdempotenciaRepository idempotencias,
                         TransaccionIdempotente transaccionIdempotente) {
        this.repository = repository;
        this.idempotencias = idempotencias;
        this.transaccionIdempotente = transaccionIdempotente;
    }

    public AlumnoService(AlumnoRepository repository) {
        this(repository, null, null);
    }

    public List<Alumno> listar() {
        // Devuelve una instantánea de los alumnos desde el adaptador activo.
        return repository.buscarTodos();
    }

    public Alumno buscar(Long id) {
        // La ausencia se interpreta como un error de aplicación explícito.
        return repository.buscarPorId(id).orElseThrow(() -> new AlumnoNoEncontradoException(id));
    }

    @Transactional
    public Alumno crear(String matricula, String nombre, String correo) {
        // Esta comprobación mejora el mensaje; el almacén vuelve a proteger unicidad.
        if (repository.existePorMatricula(matricula)) {
            throw new MatriculaDuplicadaException(matricula);
        }
        return repository.guardar(new Alumno(null, matricula, nombre, correo, EstatusAlumno.ACTIVO));
    }

    public Alumno crearConIdempotencia(String clave, String matricula, String nombre, String correo) {
        if (clave == null || clave.isBlank()) {
            return crear(matricula, nombre, correo);
        }
        String huella = calcularHuella(matricula, nombre, correo);

        // 1. Consulta si la clave ya fue registrada previamente
        if (idempotencias != null) {
            var existente = idempotencias.findById(clave);
            if (existente.isPresent()) {
                if (!existente.get().getHuella().equals(huella)) {
                    throw new IdempotenciaConflictoException(clave);
                }
                return buscar(existente.get().getAlumnoId());
            }
        }

        // 2. Intento de ejecución en transacción aislada
        try {
            if (transaccionIdempotente != null) {
                return transaccionIdempotente.ejecutar(clave, huella, matricula, nombre, correo);
            }
            return crear(matricula, nombre, correo);
        } catch (DataIntegrityViolationException | MatriculaDuplicadaException ex) {
            // Concurrencia: otra transacción simultánea confirmó la clave
            if (idempotencias != null) {
                var confirmada = idempotencias.findById(clave)
                        .orElseThrow(() -> (ex instanceof RuntimeException re ? re : new RuntimeException(ex)));
                if (!confirmada.getHuella().equals(huella)) {
                    throw new IdempotenciaConflictoException(clave);
                }
                return buscar(confirmada.getAlumnoId());
            }
            throw (ex instanceof RuntimeException re ? re : new RuntimeException(ex));
        }
    }

    public static String calcularHuella(String matricula, String nombre, String correo) {
        String normalizado = (matricula != null ? matricula.strip().toUpperCase(Locale.ROOT) : "")
                + "|" + (nombre != null ? nombre.strip() : "")
                + "|" + (correo != null ? correo.strip().toLowerCase(Locale.ROOT) : "");
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalizado.getBytes(StandardCharsets.UTF_8));
            var hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible", e);
        }
    }

    @Transactional
    public Alumno actualizar(Long id, String nombre, String correo) {
        // Recupera el estado actual y conserva identidad, matrícula y estatus.
        var actual = buscar(id);
        return repository.guardar(new Alumno(id, actual.matricula(), nombre, correo, actual.estatus()));
    }

    @Transactional
    public void eliminar(Long id) {
        // Si no existe, comunica ausencia antes de solicitar la eliminación.
        buscar(id);
        repository.eliminarPorId(id);
    }
}