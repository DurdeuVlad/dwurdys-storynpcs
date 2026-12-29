# StoryNPCs wiki

Use Python 3.12 and install the pinned packages with `pip install -r wiki/requirements.txt`. From `wiki/` run `mkdocs build --strict` or `mkdocs serve`. The source checkout needs all release tags and their blobs.

`storynpcs_data.py` selects the newest plain vX.Y.Z tag and reads the matching 1.20.1 and 26.1.2 tags. StoryNPCs Lite is read from the commit in `LITE` (`storynpcs_data.py`), the newest one that is public on CurseForge: change it with every Lite upload and read `docs/lite.md` and `docs/paper.md` again. The gallery, faces, textures, definitions and Java registries come from those Git objects. The command index groups registered literals. It does not reconstruct every argument combination. Server descriptions, limits and expanded simulation rows come from the tagged configuration reference.

For a new release, review the written examples, version exceptions and Lite source links. Compare the tables with the tagged classes after changes to Java registration syntax. Confirm the settings, command and item counts. Inspect the dialogue links, controls, narrow tables and screenshots in a browser. The shared Lifepath shell checks built links and headings.

Keep presentation in `brand/` and `templates/`. The two Atkinson font files are accompanied by their OFL licenses. The header uses the Dialogue Wand. The captain's face comes from the game skin.

Pictures in `docs/pictures/` were made in Blender to show an idea. Place one with `{{ picture("name", "caption", "alt text") }}` and never call it a screenshot. Screenshots come from `docs/promo/gallery`.
