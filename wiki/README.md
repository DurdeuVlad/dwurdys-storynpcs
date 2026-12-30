# StoryNPCs wiki

Use Python 3.12 and install the pinned packages with `pip install -r wiki/requirements.txt`. From `wiki/` run `mkdocs build --strict` or `mkdocs serve`. The source checkout needs all release tags and their blobs.

`storynpcs_data.py` selects the newest plain vX.Y.Z tag and reads the matching 1.20.1 and 26.1.2 tags. StoryNPCs Lite is read from the commit in `LITE` (`storynpcs_data.py`), the newest one that is public on CurseForge: change it with every Lite upload and read `docs/lite.md` and `docs/paper.md` again. The line "Not in Lite" names features that a new Lite may have. The gallery, faces, textures, definitions and Java registries come from those Git objects. The command index groups registered literals. It does not reconstruct every argument combination. Server descriptions, limits and expanded simulation rows come from the tagged configuration reference.

For a new release, review the written examples, version exceptions and Lite source links. Compare the tables with the tagged classes after changes to Java registration syntax. Confirm the settings, command and item counts. Inspect the dialogue links, controls, narrow tables and screenshots in a browser. The shared Lifepath shell checks built links and headings.

Keep presentation in `brand/` and `templates/`. The two Atkinson font files are accompanied by their OFL licenses. The header uses the Dialogue Wand. The captain's face comes from the game skin.

Pictures in `docs/pictures/` were made in Blender to show an idea. Place one with `{{ picture("name", "caption", "alt text") }}` and never call it a screenshot. Screenshots come from `docs/promo/gallery`, and from `docs/game/` with `{{ shot("name", "caption", "alt text") }}`.

## At every release: the version history

`/history/` shows players what each version has, what came later and what is broken in it. It is made from
`versions.txt`; how to write an entry stands at the top of that file.

1. Write the entry of the new version from its release notes, one per version number, and leave the date empty. It stays
   hidden until the tag exists. A tag without an entry only gets a link to its release notes, and the build says so.
2. If a version is only for one Minecraft version, or a line only true there, start the line with `[1.20.1]`.
3. Go through the `?` lines at the top: a problem that is fixed now becomes a `!` line of the new version, one that was
   found becomes a new `?` line.
4. The Paper plugin has its own numbers and no tags: write its versions, with their date, in `versions-lite.txt` on the
   day they are public.
