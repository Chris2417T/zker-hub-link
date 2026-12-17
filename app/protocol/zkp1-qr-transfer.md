# ZKP1 animated-QR transfer

How the car probe hands a capture to the phone with no network. The reference encoder and decoder are
`src/com/zkerhub/link/readings/QrFrames.java` and `Base45.java`; the phone scanner must match them.

## Encoding (car)

1. Take the capture text (JSON Lines, UTF-8). See `car-probe-capture.md`.
2. Gzip it.
3. Compute the CRC-32 (IEEE, as `java.util.zip.CRC32`) of the gzip bytes, as 8 uppercase hex digits.
4. Base45-encode the gzip bytes (RFC 9285, alphabet `0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:`).
5. Cut the Base45 text into chunks of 900 characters (the last one may be shorter).
6. Each chunk becomes one QR frame:

```
ZKP1:<transfer id>:<index>:<total>:<crc>:<chunk>
```

| Field | Value |
|---|---|
| `ZKP1` | Magic and version |
| transfer id | 4 characters of `0-9A-Z`, random per send |
| index | 1 … total, decimal |
| total | Number of frames, decimal |
| crc | CRC-32 of the whole gzip payload, 8 hex digits |
| chunk | Base45 text |

Every character is in the QR alphanumeric set, so the QR library picks alphanumeric mode (5.5 bits per character).
A full frame is about 924 characters and needs QR version 20 (97 × 97 modules) at error correction level M.

The car loops the frames at 5 per second (2 per second with "Slower") until the owner taps Done, or for 3 minutes.

## Decoding (phone)

- Ignore any scan that does not start with `ZKP1:` or does not split into 6 fields (split on the first 5 colons;
  Base45 itself contains `:`).
- A new transfer id, CRC or total starts a new transfer and drops the old chunks.
- Keep chunks by index; ignore repeats. Show "received k of n".
- When all n are in: join in index order, Base45-decode, check the CRC, gunzip, then parse as JSON Lines.
- On CRC failure, discard and keep scanning (the loop resends everything).

## Sizes (estimates, not yet measured on the car)

Gzip shrinks the JSON roughly 5–10×, and Base45 adds 50%. A summary capture should fit in 2–6 frames
(about 1–2 s at 5 fps once the phone locks on). A full capture with the ECARX catalogue may be 30–80 frames.
