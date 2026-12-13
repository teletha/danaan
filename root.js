const root = {
	"docs": [],
	"modules": [],
	"packages": [
		"tuatha.de.danaan.action",
		"tuatha.de.danaan.util",
		"tuatha.de.danaan.mpv",
		"tuatha.de.danaan.terminal",
		"tuatha.de.danaan.terminal.ui",
		"tuatha.de.danaan",
		"tuatha.de.danaan.showcase",
		"tuatha.de.danaan.file",
		"tuatha.de.danaan.file.ui",
		"tuatha.de.danaan.task.ui",
		"tuatha.de.danaan.setting",
		"tuatha.de.danaan.setting.ui",
		"tuatha.de.danaan.media.scan",
		"tuatha.de.danaan.media",
		"tuatha.de.danaan.media.ui",
		"tuatha.de.danaan.media.store",
		"tuatha.de.danaan.sync",
		"tuatha.de.danaan.sync.ui",
		"tuatha.de.danaan.launcher",
		"laevatain.action",
		"laevatain.action.ui",
		"laevatain.util",
		"laevatain",
		"laevatain.task",
		"laevatain.composite",
		"laevatain.component",
		"laevatain.api",
		"laevatain.preference"
	],
	"types": [
		{
			"name": "ActionCategory",
			"packageName": "tuatha.de.danaan.action",
			"type": "Enum"
		},
		{
			"name": "DanaanActions",
			"packageName": "tuatha.de.danaan.action",
			"type": "Class"
		},
		{
			"name": "ActionId",
			"packageName": "tuatha.de.danaan.action",
			"type": "Enum"
		},
		{
			"name": "ActionSurface",
			"packageName": "tuatha.de.danaan.action",
			"type": "Enum"
		},
		{
			"name": "PicasaTags",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "FileIcons",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "VideoThumbnailSettings",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "SmartTags",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "PathUtil",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "SizeFormat",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "ArchiveSettings",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "ImageTransforms",
			"packageName": "tuatha.de.danaan.util",
			"type": "Class"
		},
		{
			"name": "Mpv",
			"packageName": "tuatha.de.danaan.mpv",
			"type": "Class"
		},
		{
			"name": "Mpv.MpvException",
			"packageName": "tuatha.de.danaan.mpv",
			"type": "Exception"
		},
		{
			"name": "Mpv.Chapter",
			"packageName": "tuatha.de.danaan.mpv",
			"type": "Record"
		},
		{
			"name": "MpvNative",
			"packageName": "tuatha.de.danaan.mpv",
			"type": "Class"
		},
		{
			"name": "MpvNative.UnavailableException",
			"packageName": "tuatha.de.danaan.mpv",
			"type": "Exception"
		},
		{
			"name": "TerminalFrame",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalFrame.Mouse",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalFrame.Cell",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalFrame.Cursor",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalWindow",
			"packageName": "tuatha.de.danaan.terminal.ui",
			"type": "Class"
		},
		{
			"name": "ConsoleBackgrounds",
			"packageName": "tuatha.de.danaan.terminal.ui",
			"type": "Class"
		},
		{
			"name": "ConsolePanel",
			"packageName": "tuatha.de.danaan.terminal.ui",
			"type": "Class"
		},
		{
			"name": "TerminalFonts",
			"packageName": "tuatha.de.danaan.terminal.ui",
			"type": "Class"
		},
		{
			"name": "TerminalSession",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Class"
		},
		{
			"name": "TerminalSession.Size",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Record"
		},
		{
			"name": "TerminalSession.MouseAction",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalSession.MouseButton",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalSession.Key",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Enum"
		},
		{
			"name": "TerminalSession.State",
			"packageName": "tuatha.de.danaan.terminal",
			"type": "Enum"
		},
		{
			"name": "AppIcon",
			"packageName": "tuatha.de.danaan",
			"type": "Enum"
		},
		{
			"name": "ShowcasePanel",
			"packageName": "tuatha.de.danaan.showcase",
			"type": "Class"
		},
		{
			"name": "WindowsDisplayMode",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileBrowser",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "FileBrowser.Callback",
			"packageName": "tuatha.de.danaan.file",
			"type": "Functional"
		},
		{
			"name": "FileBrowser.Up",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileBrowser.ArchiveLocation",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileBrowser.Entry",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileLocation",
			"packageName": "tuatha.de.danaan.file",
			"type": "Interface"
		},
		{
			"name": "FileLocation.Home",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileLocation.Folder",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "WindowsShellExecute",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "FileOperations",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "FileOperations.DeleteFailureHandler",
			"packageName": "tuatha.de.danaan.file",
			"type": "Functional"
		},
		{
			"name": "FileOperations.DeleteDecision",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileOperations.DeleteAction",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileOperations.Listener",
			"packageName": "tuatha.de.danaan.file",
			"type": "Interface"
		},
		{
			"name": "FileClipboard",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "WindowsDirectory",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "WindowsDirectory.Item",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileTab",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "FileManagerPanel",
			"packageName": "tuatha.de.danaan.file.ui",
			"type": "Class"
		},
		{
			"name": "FileManagerPanel.Listener",
			"packageName": "tuatha.de.danaan.file.ui",
			"type": "Functional"
		},
		{
			"name": "FileRename",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "FileRename.Preview",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Row",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Change",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Rules",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Item",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileRename.Problem",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileRename.Width",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileRename.LetterCase",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileRename.Scope",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileTabs",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "FileTabs.Listener",
			"packageName": "tuatha.de.danaan.file",
			"type": "Functional"
		},
		{
			"name": "FileTransfer",
			"packageName": "tuatha.de.danaan.file",
			"type": "Class"
		},
		{
			"name": "FileTransfer.Plan",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileTransfer.Row",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileTransfer.Item",
			"packageName": "tuatha.de.danaan.file",
			"type": "Record"
		},
		{
			"name": "FileTransfer.Problem",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileTransfer.Status",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileTransfer.Conflict",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "FileTransfer.Mode",
			"packageName": "tuatha.de.danaan.file",
			"type": "Enum"
		},
		{
			"name": "MainWindow",
			"packageName": "tuatha.de.danaan",
			"type": "Class"
		},
		{
			"name": "TasksPanel",
			"packageName": "tuatha.de.danaan.task.ui",
			"type": "Class"
		},
		{
			"name": "Toybox",
			"packageName": "tuatha.de.danaan",
			"type": "Class"
		},
		{
			"name": "NotificationSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "WindowSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "GitSyncSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "SettingsBackup",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "FileSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "FileSettings.SizeUnit",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Enum"
		},
		{
			"name": "RecentDestinations",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "LauncherSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "LauncherSettings.ScanLocation",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Record"
		},
		{
			"name": "LauncherSettings.Modifier",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Enum"
		},
		{
			"name": "FavoriteFolders",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "TransferSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "SettingsPanel",
			"packageName": "tuatha.de.danaan.setting.ui",
			"type": "Class"
		},
		{
			"name": "SettingsPanel.Listener",
			"packageName": "tuatha.de.danaan.setting.ui",
			"type": "Interface"
		},
		{
			"name": "ConsoleSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "ConsoleSettings.Position",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Enum"
		},
		{
			"name": "ConsoleSettings.Fit",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Enum"
		},
		{
			"name": "DanbooruSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "DanbooruSettings.Queued",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Record"
		},
		{
			"name": "FileTabsSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "AppIconSettings",
			"packageName": "tuatha.de.danaan.setting",
			"type": "Class"
		},
		{
			"name": "LibraryScanner",
			"packageName": "tuatha.de.danaan.media.scan",
			"type": "Class"
		},
		{
			"name": "LibraryScanner.Listener",
			"packageName": "tuatha.de.danaan.media.scan",
			"type": "Interface"
		},
		{
			"name": "LibraryScanner.State",
			"packageName": "tuatha.de.danaan.media.scan",
			"type": "Record"
		},
		{
			"name": "LibraryStats",
			"packageName": "tuatha.de.danaan.media",
			"type": "Record"
		},
		{
			"name": "PhotoFilter",
			"packageName": "tuatha.de.danaan.media",
			"type": "Record"
		},
		{
			"name": "PhotoFilter.SortOrder",
			"packageName": "tuatha.de.danaan.media",
			"type": "Enum"
		},
		{
			"name": "Folder",
			"packageName": "tuatha.de.danaan.media",
			"type": "Record"
		},
		{
			"name": "Tag",
			"packageName": "tuatha.de.danaan.media",
			"type": "Record"
		},
		{
			"name": "PhotoInspector",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "PhotoInspector.Listener",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Interface"
		},
		{
			"name": "TagPicker",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "ViewerWindow",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "ViewerWindow.PhotoLoader",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Functional"
		},
		{
			"name": "PhotoGrid",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "PhotoGrid.SortOrderListener",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Functional"
		},
		{
			"name": "PhotoGrid.GroupMode",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Enum"
		},
		{
			"name": "FolderList",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "ScanFoldersDialog",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "ScanFoldersDialog.Listener",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Interface"
		},
		{
			"name": "TagManager",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "ViewerListener",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Functional"
		},
		{
			"name": "ThumbnailCache",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "DanbooruDialog",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "DanbooruDialog.Request",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Record"
		},
		{
			"name": "Sidebar",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Class"
		},
		{
			"name": "Sidebar.Listener",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Interface"
		},
		{
			"name": "Sidebar.Mode",
			"packageName": "tuatha.de.danaan.media.ui",
			"type": "Enum"
		},
		{
			"name": "Photo",
			"packageName": "tuatha.de.danaan.media",
			"type": "Record"
		},
		{
			"name": "PhotoImporter",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Class"
		},
		{
			"name": "PhotoImporter.AnalyzedPhoto",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Record"
		},
		{
			"name": "ImageHashes",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Class"
		},
		{
			"name": "Exif",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Class"
		},
		{
			"name": "Exif.Data",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Record"
		},
		{
			"name": "VideoImporter",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Class"
		},
		{
			"name": "Archives",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Class"
		},
		{
			"name": "Archives.Entry",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Record"
		},
		{
			"name": "LibraryTasks",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Class"
		},
		{
			"name": "LibraryTasks.DeleteResult",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Record"
		},
		{
			"name": "Library",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Class"
		},
		{
			"name": "Library.PhotoSave",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Record"
		},
		{
			"name": "Library.LibraryException",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Exception"
		},
		{
			"name": "Library.FileStamp",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Record"
		},
		{
			"name": "Library.Thumbnail",
			"packageName": "tuatha.de.danaan.media.store",
			"type": "Record"
		},
		{
			"name": "DanbooruImporter",
			"packageName": "tuatha.de.danaan.media",
			"type": "Class"
		},
		{
			"name": "DanbooruImporter.Post",
			"packageName": "tuatha.de.danaan.media",
			"type": "Record"
		},
		{
			"name": "DanbooruImporter.Rating",
			"packageName": "tuatha.de.danaan.media",
			"type": "Enum"
		},
		{
			"name": "GitSyncService",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Class"
		},
		{
			"name": "GitSyncService.Listener",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Interface"
		},
		{
			"name": "GitSyncService.RepositoryStatus",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncService.RemoteBranch",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncService.Report",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncService.Outcome",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Enum"
		},
		{
			"name": "GitSyncService.Result",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitManagementPanel",
			"packageName": "tuatha.de.danaan.sync.ui",
			"type": "Class"
		},
		{
			"name": "GitSyncLog",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Class"
		},
		{
			"name": "GitSyncEngine",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Class"
		},
		{
			"name": "GitSyncEngine.Pending",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Report",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Result",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Outcome",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Enum"
		},
		{
			"name": "GitSyncEngine.Conflict",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Record"
		},
		{
			"name": "GitSyncEngine.Side",
			"packageName": "tuatha.de.danaan.sync",
			"type": "Enum"
		},
		{
			"name": "LauncherWindow",
			"packageName": "tuatha.de.danaan.launcher",
			"type": "Class"
		},
		{
			"name": "ActionBindings",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ActionScope",
			"packageName": "laevatain.action",
			"type": "Functional"
		},
		{
			"name": "ActionPresentation",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ActionRegistry",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ActionDefinition",
			"packageName": "laevatain.action",
			"type": "Interface"
		},
		{
			"name": "ShortcutSettings",
			"packageName": "laevatain.action",
			"type": "Class"
		},
		{
			"name": "ShortcutSettings.Conflict",
			"packageName": "laevatain.action",
			"type": "Record"
		},
		{
			"name": "ShortcutPanel",
			"packageName": "laevatain.action.ui",
			"type": "Class"
		},
		{
			"name": "AutoFont",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "InspectorSupport",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Ime",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "ThemedColor",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Colors",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "OpaquePainting",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "CheckThreadViolationRepaintManager",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Language",
			"packageName": "laevatain.util",
			"type": "Class"
		},
		{
			"name": "Language.Supported",
			"packageName": "laevatain.util",
			"type": "Record"
		},
		{
			"name": "ARXTextBinding",
			"packageName": "laevatain",
			"type": "Class"
		},
		{
			"name": "TaskProgress",
			"packageName": "laevatain.task",
			"type": "Record"
		},
		{
			"name": "Task",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "Task.Subscription",
			"packageName": "laevatain.task",
			"type": "Functional"
		},
		{
			"name": "Task.VoidBody",
			"packageName": "laevatain.task",
			"type": "Functional"
		},
		{
			"name": "Task.Body",
			"packageName": "laevatain.task",
			"type": "Functional"
		},
		{
			"name": "VirtualThreadPool",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "TaskGroup",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "TaskRegistry",
			"packageName": "laevatain.task",
			"type": "Class"
		},
		{
			"name": "TaskState",
			"packageName": "laevatain.task",
			"type": "Enum"
		},
		{
			"name": "TaskContext",
			"packageName": "laevatain.task",
			"type": "Interface"
		},
		{
			"name": "ARXSettingsPane",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Section",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Block",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Card",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Row",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSettingsPane.Text",
			"packageName": "laevatain.composite",
			"type": "Record"
		},
		{
			"name": "PreferenceControls",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSectionListPanel",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXNavList",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXNavList.Row",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXSectionHeader",
			"packageName": "laevatain.composite",
			"type": "Class"
		},
		{
			"name": "ARXCheckBox",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTabPanel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXFlexPanel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXSearchField",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXPanel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXRadioButtonMenuItem",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXMenuItem",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXDivider",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXFileChooser",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXFileChooser.ChooserLocations",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXComboBox",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXSpinner",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXCheckBoxUI",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTable",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXDialog",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.RadioEntry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.CheckEntry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.MenuEntry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXContextMenu.Entry",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTextField",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXCheckBoxMenuItem",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXList",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXTextArea",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXMultiComboBox",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToggleButton",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToggle",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToast",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXToast.Severity",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXToast.Display",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXToast.Corner",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXButton",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXButton.Variant",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXWrapLabel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXSplitPane",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXLayer",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXLayer.Easing",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXLayer.Shadow",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXMenu",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXPopup",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXPopup.Animation",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXPopup.Shadow",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXPopup.Side",
			"packageName": "laevatain.component",
			"type": "Enum"
		},
		{
			"name": "ARXScrollPane",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "ARXLabel",
			"packageName": "laevatain.component",
			"type": "Class"
		},
		{
			"name": "SizeHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ContextMenuHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ContextMenuHelper.Definition",
			"packageName": "laevatain.api",
			"type": "Class"
		},
		{
			"name": "ContextMenuHelper.MenuSet",
			"packageName": "laevatain.api",
			"type": "Class"
		},
		{
			"name": "TextHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "DisableHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ButtonHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ActionHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "LabelHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ComponentHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "ContainerHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "LayoutHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "StyleHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "InteractionHelper",
			"packageName": "laevatain.api",
			"type": "Interface"
		},
		{
			"name": "Theme",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Theme.Key",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Theme.Preview",
			"packageName": "laevatain.preference",
			"type": "Record"
		},
		{
			"name": "Theme.ThemeInfo",
			"packageName": "laevatain.preference",
			"type": "Record"
		},
		{
			"name": "ThemeSettings",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Icons",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences",
			"packageName": "laevatain.preference",
			"type": "AbstractClass"
		},
		{
			"name": "Preferences.ComparablePreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.DoublePreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.LongPreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.IntPreference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Preferences.Preference",
			"packageName": "laevatain.preference",
			"type": "Class"
		},
		{
			"name": "Labeled",
			"packageName": "laevatain.preference",
			"type": "Functional"
		}
	]
}