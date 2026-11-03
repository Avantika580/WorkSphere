package com.worksphere.backend.task;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TaskSpecificationsTest {

    @Test
    void likeWildcardsInUserInputAreEscaped() {
        assertEquals("100\\%\\_done\\\\", TaskSpecifications.escapeLike("100%_done\\"));
    }
}
