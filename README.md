# Chat Application (Java Socket)

Simple multi-client chat server and clients implemented in Java.

What this repo contains
- `ChatServer.java` — TCP server using threads and length-prefixed framing.
- `ChatClient.java` — Console client with broadcast, private messages, and chunked file send/receive.
- `ChatClientGui.java` — Optional Swing GUI client.
- `ChatFileBot.java` — Small utility to send/receive files for testing.
- `testfile.txt` — Example file used in demos.
- `.gitignore`, `LICENSE`, `README.md` — repository metadata.

Key features
- Length-prefixed framing to avoid message merging/partial reads.
- Broadcast (group chat) and private messaging.
- Chunked file transfer with `FILE_START`/`FILE_CHUNK`/`FILE_END` frames (binary-safe).
- Simple console and GUI clients.

Getting started

1) Clone the repository and change into the project directory.

2) Compile:

```powershell
javac *.java
```

3) Start the server (default port 12345). To avoid conflicts you can pass a port:

```powershell
java ChatServer 12346
```

4) Start a console client and connect to the server:

```powershell
java ChatClient localhost 12346
# enter username when prompted
```

5) (Optional) Start the GUI client:

```powershell
java ChatClientGui localhost 12346 alice
```

File transfer demo (chunked)
- To send a file from a client enter:

```
/file recipient path-to-file

# Example (console):
/file ALL testfile.txt

```
- For quick automated demos use `ChatFileBot`:

```powershell
java ChatFileBot localhost 12346 Sender send Receiver testfile.txt
```

Preparing for GitHub
- This repo now excludes build artifacts via `.gitignore` and includes an `MIT` license.

Security & production notes
- This is an educational sample. For production consider:
	- TLS/SSL transport (use `SSLServerSocket` / `SSLSocket`).
	- Proper authentication (salted+hashed passwords, secure registration flow).
	- Chunk checksums, retries, resumable uploads for large files.
	- Message length limits and input validation to prevent abuse.

Contributing
- Feel free to open issues or send pull requests.

License
- MIT — see `LICENSE` file.
