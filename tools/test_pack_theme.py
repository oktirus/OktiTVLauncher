import json
import os
import unittest

import pack_theme


class PackDefaultsTest(unittest.TestCase):
    def test_defaults_must_name_items_of_the_theme(self):
        for theme in ("naruto", "ghibli", "hogwarts", "midnight"):
            with open(os.path.join(pack_theme.SOURCES_OUT, theme, "theme.json"), encoding="utf-8") as f:
                text = f.read()
            for key in ("sceneId", "techniqueId", "musicId", "highlightSoundId", "runnerHeroId"):
                manifest = json.loads(text)
                manifest["defaults"][key] = "konoha"
                with self.assertRaisesRegex(RuntimeError, f"{key}.*konoha"):
                    pack_theme.pack_manifest(manifest, "", {}, "")
            # With its own defaults the theme passes this check and stops at the empty file list.
            with self.assertRaisesRegex(RuntimeError, "missing referenced assets"):
                pack_theme.pack_manifest(json.loads(text), "", {}, "")


if __name__ == "__main__":
    unittest.main()
