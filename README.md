# Explicación reto U2
Se agregó el parámetro opcional solicitado en SaludoController.java

```java
@GetMapping("/saludo")
public Map<String, String> saludar(@RequestParam(required = false) String nombre) {
    if (nombre == null) nombre = "Mundo";
    // Jackson serializa este valor; no se construye JSON por concatenación.
    return Map.of("mensaje", "Hola " + nombre);
}
```

El parámetro se coloca como argumento del método pero se agrega un decorador antes de su declaración. El declarador RequestParam
tiene como parámetro "required = false" lo que permite manejar manualmente el comportamiento si el parámetro no está presente.
En este caso se hace que si no está presente el parámetro nombre, por defecto nombre tome el valor de "Mundo".

El nombre del argumento se toma automáticamente del nombre del argumento declarado en el método.

El código de éxito se retorna automáticamente por la API de Springboot.