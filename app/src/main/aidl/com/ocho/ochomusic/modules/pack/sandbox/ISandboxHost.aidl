package com.ocho.ochomusic.modules.pack.sandbox;

import com.ocho.ochomusic.modules.pack.sandbox.Blob;

// everything a sandboxed provider can reach in ocho: its own storage, http through ocho's guarded client, and the log
interface ISandboxHost {
    Blob get(String key);

    void set(String key, in Blob value);

    Blob http(in Blob head, in Blob body);

    void log(String message);
}
