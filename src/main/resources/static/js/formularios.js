/*
 * Detalles de los formularios.
 *
 * - Ojito en cada campo de contraseña (login y registro): muestra u oculta lo que se escribió,
 *   útil sobre todo en el celular. Sin JavaScript el campo funciona igual, solo sin el ojito.
 */
(function () {
    'use strict';

    // Ruta de img/iconos.svg, tomada de la hoja de estilos (así funciona aunque la aplicación cambie de ruta base)
    function rutaIconos() {
        const estilos = document.querySelector('link[href*="estilos.css"]');
        return estilos ? estilos.getAttribute('href').replace(/css\/estilos\.css.*$/, 'img/iconos.svg') : '/img/iconos.svg';
    }

    function icono(nombre) {
        return '<svg class="icono" aria-hidden="true" focusable="false"><use href="' + rutaIconos() + '#' + nombre + '"></use></svg>';
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('input[type="password"]').forEach(function (campo) {
            let caja = campo.parentElement;
            if (!caja.classList.contains('con-icono')) {
                caja = document.createElement('div');
                campo.before(caja);
                caja.appendChild(campo);
            }
            caja.classList.add('con-ojo');

            const boton = document.createElement('button');
            boton.type = 'button';
            boton.className = 'ver-contrasena';
            boton.setAttribute('aria-label', 'Mostrar contraseña');
            boton.innerHTML = icono('eye');
            boton.addEventListener('click', function () {
                const mostrar = campo.type === 'password';
                campo.type = mostrar ? 'text' : 'password';
                boton.innerHTML = icono(mostrar ? 'eye-off' : 'eye');
                boton.setAttribute('aria-label', mostrar ? 'Ocultar contraseña' : 'Mostrar contraseña');
                campo.focus();
            });
            caja.appendChild(boton);
        });
    });
})();
