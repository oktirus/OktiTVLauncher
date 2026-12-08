import argparse
import base64
import json
import unittest
from pathlib import Path
from unittest.mock import patch

import manage_theme_catalog as manager


class CatalogPublishTest(unittest.TestCase):
    def setUp(self):
        self.args = argparse.Namespace(confirm=True, source=None)
        self.visibility = {"naruto": True, "ghibli": False}
        self.catalog = {"schemaVersion": 1, "repository": manager.REPO_THEMES, "themes": [
            {"id": "naruto", "version": 2}, {"id": "ghibli", "version": 1},
        ]}
        self.full, self.legacy = manager.build_catalogs(self.catalog, self.visibility)
        self.uploaded = {}

    def gh(self, cmd, input_bytes=None):
        if cmd[:4] == ["gh", "api", "--method", "GET"]:
            self.assertEqual(["-f", "ref=main"], cmd[-2:])
            return json.dumps({
                "sha": "catalog-v2",
                "content": base64.b64encode(json.dumps(self.catalog).encode()).decode(),
            })
        if cmd[:4] == ["gh", "api", "-X", "PUT"]:
            payload = json.loads(input_bytes)
            self.assertEqual("catalog-v2", payload["sha"])
            self.assertEqual("main", payload["branch"])
            self.uploaded["main"] = json.loads(base64.b64decode(payload["content"]))
            return "{}"
        if cmd[:3] == ["gh", "release", "view"]:
            return '{"tagName":"v2"}'
        if cmd[:3] == ["gh", "release", "upload"]:
            self.assertEqual("v2", cmd[3])
            self.uploaded["release"] = json.loads(Path(cmd[4]).read_bytes())
            return ""
        self.fail(f"Unexpected gh command: {cmd}")

    def test_publishes_matching_revision_and_verifies_both_catalogs(self):
        with patch.object(manager, "load_visibility", return_value=self.visibility), \
                patch.object(manager, "run_gh", side_effect=self.gh), \
                patch.object(manager, "fetch_json", side_effect=[self.full, self.legacy]) as readback:
            self.assertEqual(0, manager.cmd_publish(self.args))
        self.assertEqual({"main": self.full, "release": self.legacy}, self.uploaded)
        urls = [call.args[0].split("?", 1)[0] for call in readback.call_args_list]
        self.assertEqual([manager.RAW_INDEX_URL, manager.RELEASE_INDEX_URL], urls)

    def test_readback_rejects_stale_release_even_when_ids_match(self):
        stale = {**self.legacy, "themes": [{"id": "naruto", "version": 1, "enabled": True}]}
        with patch.object(manager, "load_visibility", return_value=self.visibility), \
                patch.object(manager, "run_gh", side_effect=self.gh), \
                patch.object(manager, "fetch_json", side_effect=[self.full] + [stale] * 5), \
                patch.object(manager.time, "sleep"):
            with self.assertRaisesRegex(RuntimeError, "releases/latest"):
                manager.cmd_publish(self.args)

    def test_concurrent_change_stops_before_legacy_upload(self):
        def conflict(cmd, input_bytes=None):
            if cmd[:4] == ["gh", "api", "-X", "PUT"]:
                raise RuntimeError("HTTP 409")
            return self.gh(cmd, input_bytes)

        with patch.object(manager, "load_visibility", return_value=self.visibility), \
                patch.object(manager, "run_gh", side_effect=conflict), \
                patch.object(manager, "fetch_json") as readback:
            with self.assertRaisesRegex(RuntimeError, "409"):
                manager.cmd_publish(self.args)
        self.assertFalse(self.uploaded)
        readback.assert_not_called()

    def test_missing_main_rejects_incomplete_local_catalog(self):
        with patch.object(manager, "load_visibility", return_value=self.visibility), \
                patch.object(manager, "run_gh", side_effect=RuntimeError("gh: Not Found (HTTP 404)")) as gh, \
                patch.object(manager.os.path, "isfile", return_value=True), \
                patch.object(manager, "read_catalog_file", return_value=self.legacy):
            with self.assertRaisesRegex(RuntimeError, "ghibli"):
                manager.cmd_publish(self.args)
        gh.assert_called_once()


if __name__ == "__main__":
    unittest.main()
