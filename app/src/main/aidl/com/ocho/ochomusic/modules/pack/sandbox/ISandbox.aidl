package com.ocho.ochomusic.modules.pack.sandbox;

import com.ocho.ochomusic.modules.pack.sandbox.Blob;
import com.ocho.ochomusic.modules.pack.sandbox.ISandboxHost;
import com.ocho.ochomusic.modules.pack.sandbox.ISandboxReply;

// what ocho can ask the pack sandbox; a provider is named by the handle newBridge gave it
interface ISandbox {
    void loadPack(String packKey, in Blob[] dex);

    int newBridge(String packKey);

    Blob open(int bridge, String entry);

    void attach(int bridge, ISandboxHost host);

    Blob ask(int bridge, String method, in Blob args);

    oneway void start(int bridge, long id, String method, in Blob args, in Blob data, ISandboxReply reply);

    oneway void cancel(int bridge, long id);

    void close(int bridge);
}
