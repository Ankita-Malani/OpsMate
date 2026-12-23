package com.opsmate.knowledge;

import static com.opsmate.common.OpsmateConstant.EMBEDDING_DIMENSIONS;


import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Offline stand-in for the real (Gemini) embeddings: a hashed bag-of-words vector (1536 dims, L2-normalised).
 * Good enough to exercise pgvector end to end locally; NOT semantically meaningful. "local" profile only.
 */
@Component
@Profile("local")
class LocalEmbeddingModel implements EmbeddingModel {


    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> out = new ArrayList<>();
        int index = 0;
        for (String text : request.getInstructions()) {
            out.add(new Embedding(vector(text), index++));
        }
        return new EmbeddingResponse(out);
    }

    @Override
    public float[] embed(Document document) {
        return vector(document.getText());
    }

    @Override
    public int dimensions() {
        return EMBEDDING_DIMENSIONS;
    }

    private static float[] vector(String text) {
        float[] v = new float[EMBEDDING_DIMENSIONS];
        if (text != null) {
            for (String token : text.toLowerCase().split("\\W+")) {
                if (!token.isEmpty()) {
                    v[Math.floorMod(token.hashCode(), EMBEDDING_DIMENSIONS)] += 1f;
                }
            }
        }
        double norm = 0;
        for (float f : v) {
            norm += f * f;
        }
        if (norm == 0) {
            v[0] = 1f;
            return v;
        }
        float inv = (float) (1.0 / Math.sqrt(norm));
        for (int i = 0; i < v.length; i++) {
            v[i] *= inv;
        }
        return v;
    }
}
