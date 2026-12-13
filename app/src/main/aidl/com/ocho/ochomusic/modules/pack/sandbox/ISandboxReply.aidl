package com.ocho.ochomusic.modules.pack.sandbox;

import com.ocho.ochomusic.modules.pack.sandbox.Blob;

// how a slow call in the sandbox answers ocho
oneway interface ISandboxReply {
    void step(in Blob json);

    void done(in Blob json);

    void failed(String message);
}
