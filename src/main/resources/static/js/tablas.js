/*
 * Flechitas de las columnas (ordenar y filtrar).
 *
 * Cada flechita es un <details>: funciona aun sin JavaScript. Este archivo solo lo hace más cómodo:
 * - abre una a la vez y la cierra al hacer clic afuera o con Esc;
 * - coloca el panel sobre la página (position: fixed) para que la tabla no lo recorte
 *   cuando tiene pocos renglones o se desplaza de lado en el celular, y lo mueve junto con su flechita.
 */
(function () {
    'use strict';

    const MARGEN = 8;

    function cerrarTodas(excepto) {
        document.querySelectorAll('details.flechita[open]').forEach(function (d) {
            if (d !== excepto) {
                d.open = false;
            }
        });
    }

    function colocar(flechita) {
        const panel = flechita.querySelector('.flechita-panel');
        const boton = flechita.querySelector('summary').getBoundingClientRect();
        panel.style.position = 'fixed';
        const ancho = panel.offsetWidth;
        const alto = panel.offsetHeight;
        let izquierda = Math.min(boton.left, window.innerWidth - ancho - MARGEN);
        let arriba = boton.bottom + 4;
        if (arriba + alto > window.innerHeight - MARGEN && boton.top - alto - 4 > MARGEN) {
            arriba = boton.top - alto - 4; // no cabe abajo: se abre hacia arriba
        }
        panel.style.left = Math.max(MARGEN, izquierda) + 'px';
        panel.style.top = arriba + 'px';
    }

    document.addEventListener('toggle', function (e) {
        const flechita = e.target;
        if (!(flechita instanceof HTMLDetailsElement) || !flechita.classList.contains('flechita') || !flechita.open) {
            return;
        }
        cerrarTodas(flechita);
        colocar(flechita);
        const campo = flechita.querySelector('input:not([type=hidden])');
        if (campo && window.matchMedia('(pointer: fine)').matches) {
            campo.focus(); // en celular no, para que no salte el teclado
        }
    }, true);

    document.addEventListener('click', function (e) {
        if (!e.target.closest('details.flechita')) {
            cerrarTodas(null);
        }
    });

    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') {
            cerrarTodas(null);
        }
    });

    // Los campos vacíos no se mandan, para que la dirección quede limpia (…?piso=1 en lugar de …?numero=&piso=1)
    document.addEventListener('submit', function (e) {
        if (e.target.closest('.flechita-panel')) {
            e.target.querySelectorAll('input, select').forEach(function (campo) {
                if (campo.value.trim() === '') {
                    campo.disabled = true;
                }
            });
        }
    });

    // Al desplazar la página o la tabla, el panel sigue a su flechita; si la flechita ya no se ve, se cierra
    function reacomodar() {
        document.querySelectorAll('details.flechita[open]').forEach(function (flechita) {
            const boton = flechita.querySelector('summary').getBoundingClientRect();
            if (boton.bottom < 0 || boton.top > window.innerHeight || boton.right < 0 || boton.left > window.innerWidth) {
                flechita.open = false;
            } else {
                colocar(flechita);
            }
        });
    }
    window.addEventListener('resize', reacomodar);
    document.addEventListener('scroll', reacomodar, true);
})();
