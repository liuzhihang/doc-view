package com.liuzhihang.doc.view.service.skill;

import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import junit.framework.TestCase;

import java.lang.reflect.Proxy;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Test-only application boundary for native filesystem and actual client checks. */
public abstract class PortableSkillAcceptanceCase extends TestCase {
    private ExecutorService executor;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        executor = Executors.newSingleThreadExecutor();
        Application application = (Application) Proxy.newProxyInstance(
                Application.class.getClassLoader(), new Class<?>[]{Application.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "executeOnPooledThread" -> args[0] instanceof Runnable runnable
                            ? executor.submit(runnable) : executor.submit((Callable<?>) args[0]);
                    case "getDefaultModalityState", "getCurrentModalityState", "getAnyModalityState" -> ModalityState.nonModal();
                    case "toString" -> "isolated release acceptance application";
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
        ApplicationManager.setApplication(application);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            ApplicationManager.setApplication(null);
        } finally {
            executor.shutdownNow();
            super.tearDown();
        }
    }
}
