package mx.edu.backendacademico.exception;

public class IdempotenciaConflictoException extends RuntimeException {
    public IdempotenciaConflictoException(String clave) {
        super("La clave de idempotencia '" + clave + "' ya fue utilizada con un contenido diferente");
    }
}
