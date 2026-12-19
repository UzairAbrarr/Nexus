package com.nexus.agents;

import com.nexus.model.ActionRequest;
import com.nexus.model.DataCenterSnapshot;

import java.util.List;

/** An agent capability: look at an immutable snapshot, publish messages, and optionally propose actions. */
public interface Observer {
    /**
     * @param snap immutable snapshot, non-null
     * @param bus  where to publish observations, non-null
     * @return proposed actions (possibly empty), never null
     */
    List<ActionRequest> observe(DataCenterSnapshot snap, EventBus bus);
}
