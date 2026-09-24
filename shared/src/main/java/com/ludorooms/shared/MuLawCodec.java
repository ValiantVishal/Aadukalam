package com.ludorooms.shared;

/**
 * ITU-T G.711 Mu-Law (µ-law) PCM Encoder/Decoder.
 * Converts 16-bit linear PCM audio samples (little-endian byte array)
 * to 8-bit Mu-Law compressed bytes and vice versa to halve voice bandwidth.
 */
public final class MuLawCodec {

    private static final int BIAS = 0x84; // 132
    private static final int CLIP = 32635;

    private static final int[] QUANT_TABLE = {
        0, 0, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 3, 3, 3, 3,
        4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4,
        5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5,
        5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7
    };

    private MuLawCodec() {
        // Utility class
    }

    /**
     * Encodes a single 16-bit signed PCM sample to an 8-bit Mu-Law byte.
     *
     * @param pcmSample 16-bit signed PCM sample (-32768 to 32767)
     * @return 8-bit mu-law encoded byte
     */
    public static byte encodeSample(short pcmSample) {
        int sign = (pcmSample >> 8) & 0x80;
        int sample = pcmSample;
        if (sign != 0) {
            sample = -sample;
        }
        if (sample > CLIP) {
            sample = CLIP;
        }

        sample = sample + BIAS;
        int exponent = QUANT_TABLE[(sample >> 7) & 0xFF];
        int mantissa = (sample >> (exponent + 3)) & 0x0F;

        byte mulaw = (byte) ~(sign | (exponent << 4) | mantissa);
        return mulaw;
    }

    /**
     * Decodes a single 8-bit Mu-Law byte to a 16-bit signed PCM sample.
     *
     * @param mulawByte 8-bit mu-law encoded byte
     * @return 16-bit signed PCM sample
     */
    public static short decodeSample(byte mulawByte) {
        int mulaw = ~mulawByte & 0xFF;
        int sign = mulaw & 0x80;
        int exponent = (mulaw >> 4) & 0x07;
        int mantissa = mulaw & 0x0F;

        int sample = ((mantissa << 3) + 0x84) << exponent;
        sample -= BIAS;

        if (sign != 0) {
            sample = -sample;
        }
        return (short) Math.max(-32768, Math.min(32767, sample));
    }

    /**
     * Encodes a buffer of 16-bit PCM (little endian) into 8-bit Mu-Law bytes.
     *
     * @param pcmBytes little-endian 16-bit PCM bytes
     * @param offset starting index in pcmBytes
     * @param length number of PCM bytes to process (must be even)
     * @return compressed Mu-Law byte array of size length / 2
     */
    public static byte[] encode(byte[] pcmBytes, int offset, int length) {
        int numSamples = length / 2;
        byte[] mulawBytes = new byte[numSamples];

        for (int i = 0; i < numSamples; i++) {
            int pcmIndex = offset + (i * 2);
            short sample = (short) ((pcmBytes[pcmIndex] & 0xFF) | (pcmBytes[pcmIndex + 1] << 8));
            mulawBytes[i] = encodeSample(sample);
        }
        return mulawBytes;
    }

    /**
     * Decodes a buffer of 8-bit Mu-Law bytes into 16-bit PCM (little endian) bytes.
     *
     * @param mulawBytes compressed Mu-Law byte array
     * @param offset starting index in mulawBytes
     * @param length number of bytes to decode
     * @return decompressed 16-bit little-endian PCM byte array of size length * 2
     */
    public static byte[] decode(byte[] mulawBytes, int offset, int length) {
        byte[] pcmBytes = new byte[length * 2];

        for (int i = 0; i < length; i++) {
            short sample = decodeSample(mulawBytes[offset + i]);
            int pcmIndex = i * 2;
            pcmBytes[pcmIndex] = (byte) (sample & 0xFF);
            pcmBytes[pcmIndex + 1] = (byte) ((sample >> 8) & 0xFF);
        }
        return pcmBytes;
    }
}
