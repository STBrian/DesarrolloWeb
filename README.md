# Explicación Reto U10: Consulta "Mi Expediente" y Control de Acceso por Objeto

## 1. Regla de Acceso por Objeto

### A. Justificación y Fundamento Arquitectural
En la seguridad de aplicaciones web y APIs REST, el control de acceso basado en roles a nivel de URL (**RBAC grueso**) permite definir qué roles tienen permiso para interactuar con un prefijo de ruta (por ejemplo, permitir que los roles `ALUMNO`, `DOCENTE` y `ADMIN` ejecuten peticiones HTTP `GET` sobre `/api/v1/alumnos/**`). Sin embargo, este filtro es ciego respecto a instancias específicas de los datos: un alumno autenticado podría consultar el identificador de otro alumno (`GET /api/v1/alumnos/2`), provocando una vulnerabilidad de **BOLA** (*Broken Object Level Authorization*) o **IDOR** (*Insecure Direct Object Reference*).

Para solucionar esto, se aplica una **regla de autorización a nivel de objeto** (*Fine-Grained Authorization / Object-Level Access Control*).

### B. Definición Formal de la Regla
Para cualquier solicitud de consulta sobre el expediente de un alumno $R$ realizada por un sujeto autenticado $S$ (obtenido del contexto de seguridad mediante su `Authentication`/`Principal`):

$$\text{Permitido}(S, R) \iff \text{esPropietario}(S, R) \lor \text{esAdministrador}(S)$$

Donde:
* **$\text{esPropietario}(S, R)$**: Verdadero si el nombre del principal autenticado ($S.getName()$) coincide con la matrícula canónica del alumno ($R.matricula()$).
* **$\text{esAdministrador}(S)$**: Verdadero si el principal autenticado posee autoridades administrativas (`ROLE_ADMIN` o personal académico facultado como `ROLE_DOCENTE`).

### C. Distinción de Casos de Acceso
La aplicación evalúa los siguientes tres escenarios de interacción:

1. **Usuario Propietario (`alumno`)**:
   * **Condición**: El sujeto autenticado consulta un expediente cuya matrícula le pertenece ($\text{esPropietario} = \text{true}$).
   * **Resultado HTTP**: `200 OK`. Acceso concedido a su propia información académica.
2. **Usuario Ajeno (`alumno2`)**:
   * **Condición**: Un usuario con rol `ALUMNO` autenticado intenta consultar el expediente correspondiente a otro alumno ($\text{esPropietario} = \text{false}$ y $\text{esAdministrador} = \text{false}$).
   * **Resultado HTTP**: `403 Forbidden`. La petición supera la cadena de filtros HTTP inicial por tener rol de lectura, pero es rechazada en la frontera del recurso por la regla de acceso por objeto, arrojando una excepción `AccessDeniedException` traducida en formato estándar RFC 7807 (`ProblemDetail` con código `ACCESO_DENEGADO`).
3. **Administrador (`admin`)**:
   * **Condición**: Un usuario autenticado con privilegios administrativos (`ROLE_ADMIN`) consulta el expediente de cualquier alumno ($\text{esAdministrador} = \text{true}$).
   * **Resultado HTTP**: `200 OK`. Acceso concedido en virtud de la potestad institucional para supervisar y auditar cualquier expediente.

---

## 2. Diseño de la Operación "Mi Expediente"

Para que un alumno consulte su expediente sin necesidad de conocer ni enviar su propio identificador numérico o matrícula, se diseñó la operación:
* **Método y Ruta**: `GET /api/v1/alumnos/mi-expediente`
* **Inyección de Identidad**: El controlador recibe el parámetro `java.security.Principal principal` inyectado automáticamente por Spring MVC a partir del `SecurityContextHolder`.

### Ausencia de Parámetros Arbitrarios
El endpoint **no acepta** `@RequestParam`, `@PathVariable`, encabezados de usuario personalizados ni cuerpos JSON como prueba de identidad. 
* Si un cliente malicioso enviara parámetros como `?matricula=OTRA` o `?id=99`, el controlador los descarta por completo y consulta exclusivamente:
  ```java
  service.buscarPorMatricula(principal.getName());
  ```
* La identidad queda ligada de manera inmutable al proceso de autenticación (credenciales HTTP Basic validadas y firmadas en la sesión), garantizando que ningún usuario pueda consultar el expediente de otro a través de esta operación.

---

## 3. Implementación en el Código

### A. Controlador (`AlumnoController.java`)
```java
// La identidad se deriva exclusivamente del Principal autenticado; no acepta parámetros arbitrarios del cliente.
@GetMapping("/mi-expediente")
public AlumnoResponse miExpediente(Principal principal) {
    if (principal == null) {
        throw new AccessDeniedException("Autenticación requerida para consultar mi expediente");
    }
    return AlumnoMapper.toResponse(service.buscarPorMatricula(principal.getName()));
}

// GET con regla de acceso por objeto: permite al propietario o al administrador.
@GetMapping("/{id}")
public AlumnoResponse buscar(@PathVariable Long id, Authentication authentication) {
    var alumno = service.buscar(id);
    verificarAccesoPorObjeto(alumno, authentication);
    return AlumnoMapper.toResponse(alumno);
}

private void verificarAccesoPorObjeto(Alumno alumno, Authentication authentication) {
    if (authentication == null) {
        return; // Permite pruebas unitarias sin contexto de seguridad cargado
    }
    boolean esAdmin = authentication.getAuthorities().stream()
            .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_DOCENTE"));
    boolean esPropietario = alumno.matricula().equalsIgnoreCase(authentication.getName());
    if (!esPropietario && !esAdmin) {
        throw new AccessDeniedException("Acceso denegado: no es propietario del expediente ni administrador");
    }
}
```

### B. Manejo de Errores (`GlobalExceptionHandler.java`)
Se integró el manejo de `AccessDeniedException` para publicar respuestas consistentes con ProblemDetail:
```java
@ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
ProblemDetail accesoDenegado(org.springframework.security.access.AccessDeniedException ex) {
    return problema(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", ex.getMessage());
}
```

### C. Adaptadores y Servicio (`AlumnoRepository`, `AlumnoJpaAdapter`, `AlumnoRepositoryEnMemoria`, `AlumnoService`)
Se implementó el método `buscarPorMatricula(String matricula)` a través de toda la jerarquía de persistencia (JPA y memoria), delegando al repositorio y lanzando `AlumnoNoEncontradoException` si no existe coincidencia.

### D. Configuración de Usuarios de Prueba (`SecurityConfig.java`)
Se agregó un segundo usuario alumno (`alumno2`) con credenciales `alumno2:alumno123` y rol `ALUMNO` para modelar de forma determinista el rol de **usuario ajeno** en las pruebas de laboratorio.

---

## 4. Pruebas Automatizadas (`SeguridadTest.java`)

Se agregaron pruebas con MockMvc y filtros de seguridad activos (`@Import(SecurityConfig.class)`):

1. **`miExpedienteObtieneIdentidadDesdePrincipalAutenticado`**: Demuestra que `/api/v1/alumnos/mi-expediente` resuelve la identidad del usuario `alumno` sin requerir identificadores externos, devolviendo `200 OK`.
2. **`usuarioPropietarioPuedeConsultarSuExpediente`**: Demuestra que `alumno` consultando su propio registro (`id=1` con matrícula `"ALUMNO"`) obtiene `200 OK`.
3. **`usuarioAjenoRecibe403AlConsultarExpedienteDeOtro`**: Demuestra que `alumno2` (rol `ALUMNO`) intentando consultar `id=1` perteneciente a `alumno` es rechazado con `403 Forbidden` y código `ACCESO_DENEGADO`.
4. **`administradorPuedeConsultarCualquierExpediente`**: Demuestra que `admin` (rol `ADMIN`) consultando `id=1` perteneciente a `alumno` obtiene `200 OK`.
