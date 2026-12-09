/*
 * Detalles de los formularios.
 *
 * - Ojito en cada campo de contraseña (login y registro): muestra u oculta lo que se escribió,
 *   útil sobre todo en el celular. Sin JavaScript el campo funciona igual, solo sin el ojito.
 * - Campos que solo aceptan ciertos caracteres (data-solo):
 *     "letra"   → una sola letra de la A a la Z, en mayúscula (torre);
 *     "numero3" → solo números, máximo 3 (número interior);
 *     "piso"    → un solo número del 1 al 9.
 * - Caseta: al elegir a una visita con pase QR para hoy, aparece el aviso de que lo escaneen.
 *   El servidor valida lo mismo, por si alguien manda el dato sin pasar por aquí.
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

    const LIMPIEZAS = {
        letra: function (texto) {
            const letras = texto.toUpperCase().replace(/[^A-Z]/g, '');
            return letras.slice(-1); // si escriben otra, se queda la última
        },
        numero3: function (texto) {
            return texto.replace(/\D/g, '').slice(0, 3);
        },
        piso: function (texto) {
            return texto.replace(/[^1-9]/g, '').slice(-1);
        }
    };

    function avisoDePase() {
        const lista = document.getElementById('visitanteId');
        const aviso = document.getElementById('avisoPase');
        if (lista && aviso) {
            const elegida = lista.options[lista.selectedIndex];
            aviso.hidden = !(elegida && elegida.dataset.pase === 'si');
        }
    }

    document.addEventListener('change', function (e) {
        if (e.target.id === 'visitanteId') {
            avisoDePase();
        }
    });

    document.addEventListener('input', function (e) {
        const campo = e.target;
        const limpiar = campo.dataset && LIMPIEZAS[campo.dataset.solo];
        if (limpiar) {
            const limpio = limpiar(campo.value);
            if (limpio !== campo.value) {
                campo.value = limpio;
            }
        }
    });

    document.addEventListener('DOMContentLoaded', function () {
        avisoDePase(); // por si la página regresó con un visitante ya elegido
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
