package com.lucidity.eval.engine;

import com.lucidity.eval.model.AssistantOutput;
import com.lucidity.eval.model.CheckFinding;
import com.lucidity.eval.model.EvalCase;
import java.util.List;

public interface SemanticJudge {
    List<CheckFinding> scoreUsefulness(EvalCase evalCase, AssistantOutput output, EvalConfig config);
}
