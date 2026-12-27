package com.liuzhihang.doc.view.service.export;

import com.liuzhihang.doc.view.service.export.ProjectDocumentSkips.Item;
import com.liuzhihang.doc.view.service.export.ProjectDocumentSkips.Reason;
import junit.framework.TestCase;
import org.junit.Assert;

import java.util.List;

public final class ProjectDocumentSkipsTest extends TestCase {
    public void testCountContinuesWhenTheSampleIsFullAndResultsAreImmutable() {
        var collector = new ProjectDocumentSkips.Collector();
        for (int i = 0; i < 113; i++) {
            collector.add(Reason.IDENTITY, "web", "example.Api", "find" + i, "src/Api.java", i + 1);
        }
        var skipped = collector.result();
        assertEquals(113, skipped.count());
        assertEquals(100, skipped.items().size());
        assertEquals(new Item(Reason.IDENTITY, "web", "example.Api", "find99", "src/Api.java", 100),
                skipped.items().getLast());
        Assert.assertThrows(UnsupportedOperationException.class, () -> skipped.items().clear());
    }

    public void testUnsafeLocationsAndLabelsAreOmitted() {
        for (String path : List.of("/outside/Api.java", "C:/outside/Api.java", "C:\\outside\\Api.java",
                "//host/path", "../Api.java", "src/../Api.java", "src/Api.java\nprivate", "file:///outside")) {
            var item = new Item(Reason.SOURCE, "/private/module", "example.\u202EApi", "find", path, 12);
            assertNull(item.module());
            assertNull(item.className());
            assertNull(item.path());
            assertNull(item.line());
            assertEquals("find", item.method());
        }
    }
}
