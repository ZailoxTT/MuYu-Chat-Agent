package com.muyuchat.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

// B45/S2: the image-page model dropdown must distinguish "capabilities still being prepared" from
// "the catalog really has no models". Only the local source can be in the loading state; the cloud
// rows are projected synchronously from state.cloudModels and keep their existing wording.
class ImageEngineSwitcherEmptyStateTest {
    @Test
    fun localEmptyStateShowsLoadingUntilTheCatalogRowsArePrepared() {
        assertEquals("Loading local raw image models…", imageEngineMenuEmptyText(isCloud = false, loading = true))
        assertEquals("There is no local map model", imageEngineMenuEmptyText(isCloud = false, loading = false))
    }

    @Test
    fun cloudEmptyStateKeepsItsWordingRegardlessOfTheLocalLoadingFlag() {
        assertEquals("There is no cloud map model", imageEngineMenuEmptyText(isCloud = true, loading = true))
        assertEquals("There is no cloud map model", imageEngineMenuEmptyText(isCloud = true, loading = false))
    }
}