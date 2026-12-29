# A timelapse run is a folder

A timelapse can write hundreds of frames. Listing each one in the manager buries every other screenshot, so each run is saved in `screenshots/timelapse/<start time>/` and the main list shows one folder row.

A burst stays grouped by filename (ADR-0006) because a burst is a handful of frames and the list has to rebuild with no file reads. A timelapse folder is the opposite trade: the main list reads each run folder once so the frames never appear as their own rows. The folder name uses the same `yyyy-MM-dd_HH.mm.ss` stamp as a screenshot, with the same `_2` suffix when two runs start in one second.

The row is drawn as a folder, labelled Timelapse, with its frame count. The selected row has an Open control; double-click and Enter open it as well. The manager's Folder button stays the way to the screenshots folder on disk. Opening the row lists that folder. While the folder is selected, the preview is a grid of up to twelve of its frames. Star and share act on the frame the folder shows, or on the selected frame once it is open. Delete and rename take the whole folder. Export animation writes the run's frames in name order, which is capture order for the names the run itself writes.
