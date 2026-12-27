package com.jeib.ui;

import static com.jeib.i18n.Messages.ltr;
import static com.jeib.i18n.Messages.t;

import com.jeib.service.AppInfo;
import com.jeib.service.UpdateService;
import java.util.Optional;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;

/** Keeps the Settings controls responsive while jDeploy checks or installs a release. */
public final class UpdatesViewModel {

    private final UpdateService service;
    private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper();
    private final ReadOnlyObjectWrapper<UpdateService.Available> available = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyStringWrapper status = new ReadOnlyStringWrapper("");

    public UpdatesViewModel(UpdateService service) {
        this.service = service;
    }

    String installedVersion() { return t("Installed version {0}", ltr(AppInfo.VERSION)); }
    ReadOnlyBooleanProperty busyProperty() { return busy.getReadOnlyProperty(); }
    ReadOnlyObjectProperty<UpdateService.Available> availableProperty() { return available.getReadOnlyProperty(); }
    ReadOnlyStringProperty statusProperty() { return status.getReadOnlyProperty(); }

    void check() {
        available.set(null);
        status.set(t("Checking for updates…"));
        var task = new Task<Optional<UpdateService.Available>>() {
            @Override
            protected Optional<UpdateService.Available> call() throws Exception {
                return service.check();
            }
        };
        task.setOnSucceeded(event -> {
            busy.set(false);
            var release = task.getValue().orElse(null);
            available.set(release);
            status.set(release == null ? t("Jeib is up to date.")
                    : t("Version {0} is available.", ltr(release.version())));
        });
        task.setOnFailed(event -> failed(task, t("Couldn’t check for updates. Check your connection and try again.")));
        start(task);
    }

    void update() {
        var release = available.get();
        if (release == null || busy.get()) {
            return;
        }
        if (!release.canInstall()) {
            Links.browse(UpdateService.RELEASES, () -> status.set(t("Couldn’t open the releases page.")));
            return;
        }

        status.set(t("Installing the update. Jeib will restart when it’s ready."));
        var task = new Task<Void>() {
            @Override
            protected Void call() throws Exception {
                service.installAndRestart();
                return null;
            }
        };
        task.setOnSucceeded(event -> Platform.exit());
        task.setOnFailed(event -> failed(task, t("Couldn’t install the update. Try again.")));
        start(task);
    }

    private void start(Task<?> task) {
        busy.set(true);
        Thread.ofVirtual().name("jeib-update").start(task);
    }

    private void failed(Task<?> task, String message) {
        busy.set(false);
        status.set(message);
        System.getLogger(UpdatesViewModel.class.getName()).log(System.Logger.Level.WARNING,
                "Jeib update operation failed", task.getException());
    }
}
