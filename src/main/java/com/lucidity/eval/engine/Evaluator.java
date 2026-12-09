package com.lucidity.eval.engine;

import com.lucidity.eval.model.AssistantOutput;
import com.lucidity.eval.model.CheckFinding;
import com.lucidity.eval.model.EvalCase;
import java.util.List;

public interface Evaluator {
    String dimension();
    List<CheckFinding> evaluate(EvalCase evalCase, AssistantOutput output, EvalConfig config);
}
