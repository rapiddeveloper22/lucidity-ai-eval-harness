package com.lucidity.eval.io;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidity.eval.model.EvalCase;

import java.io.File;
import java.io.IOException;
import java.util.List;

public class DatasetLoader {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static List<EvalCase> loadCases(String path) throws IOException {
        return MAPPER.readValue(new File(path), new TypeReference<List<EvalCase>>() {});
    }
}
