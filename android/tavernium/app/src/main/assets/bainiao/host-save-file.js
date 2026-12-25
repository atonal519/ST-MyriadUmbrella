// Shared by the normal click handler and Android DownloadListener, inside the page's token closure.
function savePageFile(url, name, mime, object) {
    function failed() { bridge.saveBlob(name, mime, null); }
    function read(blob) {
        const reader = new FileReader();
        reader.onerror = failed;
        reader.onload = () => {
            const content = String(reader.result || '');
            const comma = content.indexOf(',');
            if (comma < 0) return failed();
            bridge.saveBlob(name, blob.type || mime || 'application/octet-stream', content.slice(comma + 1));
        };
        reader.readAsDataURL(blob);
    }
    if (object) return read(object);
    window.fetch(url).then(response => {
        if (response.ok === false) throw new Error('File unavailable');
        return response.blob();
    }).then(read).catch(failed);
}
