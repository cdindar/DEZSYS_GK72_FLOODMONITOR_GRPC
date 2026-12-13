const API = '/api/v1';
let stationNames = {};   // id -> Name, fuer die Spalte "Station"

// aktuell gewaehltes Format: 'json' oder 'xml'
function format() {
    return $('input[name=format]:checked').val();
}

// GET-Anfrage an die REST-Schnittstelle, Format ueber den Accept-Header
function apiGet(path, params) {
    return $.ajax({
        url: API + path,
        data: params,
        headers: { Accept: format() === 'xml' ? 'application/xml' : 'application/json' },
        dataType: format()           // jQuery parst die Antwort als JSON bzw. als XML-Dokument
    });
}

// XML-Element -> JS-Objekt (jedes Kind-Element wird ein Feld)
function xmlToObject(element) {
    const obj = {};
    $(element).children().each(function () {
        obj[this.nodeName] = $(this).text();
    });
    return obj;
}

// Liste aus der Antwort holen: JSON ist schon ein Array, XML ist <List><item>...</item></List>
function toList(data) {
    if (format() === 'xml') {
        return $(data).find('List > item').map(function () { return xmlToObject(this); }).get();
    }
    return data;
}

// einzelnes Objekt aus der Antwort holen
function toObject(data) {
    return format() === 'xml' ? xmlToObject(data.documentElement) : data;
}

// verstaendliche Fehlermeldung aus der Fehlerantwort (JSON oder XML) holen
function showError(xhr) {
    let message = 'Fehler ' + xhr.status;
    if (xhr.status === 0) {
        message = 'Server nicht erreichbar';
    } else {
        try {
            message += ': ' + JSON.parse(xhr.responseText).message;
        } catch (e) {
            try {
                message += ': ' + $($.parseXML(xhr.responseText)).find('message').text();
            } catch (e2) { /* keine lesbare Fehlermeldung */ }
        }
    }
    $('#error').text(message);
}

// datetime-local Eingabe -> ISO-8601 (UTC), leer bleibt leer
function toIso(value) {
    return value ? new Date(value).toISOString() : undefined;
}

function levelSpan(level) {
    return $('<span>').addClass(level).text(level);
}

function loadStations() {
    apiGet('/stations').done(function (data) {
        $('#error').text('');
        const select = $('#station').empty();
        toList(data).forEach(function (s) {
            stationNames[s.id] = s.name;
            select.append($('<option>').val(s.id).text(s.id + ' - ' + s.name + ' (' + s.river + ')'));
        });
        refresh();
    }).fail(showError);
}

function loadLatest() {
    const id = $('#station').val();
    apiGet('/stations/' + id + '/measurements/latest').done(function (data) {
        const m = toObject(data);
        $('#latest').empty().append(
            new Date(m.timestamp).toLocaleString() + ' | Wasserstand ' + m.waterLevel + ' cm | Durchfluss ' + m.flowRate +
            ' m³/s | Regen ' + m.rainfall + ' mm/h | Temperatur ' + m.temperature +
            ' °C | Akku ' + m.batteryLevel + ' % | ' + m.status + ' | ', levelSpan(m.warningLevel));
    }).fail(function (xhr) {
        $('#latest').text('-');
        showError(xhr);
    });
}

function loadHistory() {
    const id = $('#station').val();
    const params = { limit: 50 };
    if ($('#from').val()) params.from = toIso($('#from').val());
    if ($('#to').val()) params.to = toIso($('#to').val());
    if ($('#warningLevel').val()) params.warningLevel = $('#warningLevel').val();

    apiGet('/stations/' + id + '/measurements', params).done(function (data) {
        $('#error').text('');
        const tbody = $('#history').empty();
        toList(data).forEach(function (m) {
            $('<tr>').append(
                $('<td>').text(stationNames[m.stationId] || m.stationId),
                $('<td>').text(new Date(m.timestamp).toLocaleString()),
                $('<td>').text(m.waterLevel),
                $('<td>').text(m.flowRate),
                $('<td>').text(m.rainfall),
                $('<td>').text(m.batteryLevel),
                $('<td>').text(m.status),
                $('<td>').addClass(m.warningLevel).text(m.warningLevel)
            ).appendTo(tbody);
        });
        if (tbody.children().length === 0) {
            tbody.append('<tr><td colspan="8">Keine Messwerte gefunden</td></tr>');
        }
    }).fail(showError);
}

function refresh() {
    if (!$('#station').val()) return;
    loadLatest();
    loadHistory();
}

$(function () {
    // Ladeanzeige, solange eine Anfrage laeuft
    $(document).ajaxStart(function () { $('#loading').show(); });
    $(document).ajaxStop(function () { $('#loading').hide(); });

    $('#station').on('change', refresh);
    $('input[name=format]').on('change', refresh);
    $('#filter').on('click', loadHistory);

    // periodisch aktualisieren
    setInterval(function () {
        if ($('#autoRefresh').is(':checked')) refresh();
    }, 10000);

    loadStations();
});
