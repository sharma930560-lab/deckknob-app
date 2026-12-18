import argparse
import json
import os
import sys

from .audio_engine import AudioValidationError, JobCancelledError, separate_audio


def _emit(payload: dict):
    sys.stdout.write(json.dumps(payload) + '\n')
    sys.stdout.flush()


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description='Isolated Demucs stem separation subprocess')
    parser.add_argument('--input', required=True, help='Absolute path to validated original audio file')
    parser.add_argument('--output-dir', required=True, help='Temporary output directory for stems')
    parser.add_argument('--extract-vocals', action='store_true')
    parser.add_argument('--extract-instrumental', action='store_true')
    args = parser.parse_args(argv)

    def progress_cb(pct: int, msg: str):
        _emit({'type': 'progress', 'progress': pct, 'message': msg})

    try:
        result = separate_audio(
            file_path=os.path.abspath(args.input),
            output_dir=os.path.abspath(args.output_dir),
            extract_vocals=args.extract_vocals,
            extract_instrumental=args.extract_instrumental,
            progress_cb=progress_cb,
            cancel_cb=None,
        )
        _emit({'type': 'result', 'result': result})
        return 0
    except JobCancelledError as exc:
        _emit({'type': 'cancelled', 'message': str(exc)})
        return 2
    except AudioValidationError as exc:
        _emit({'type': 'error', 'kind': 'validation', 'message': str(exc)})
        return 3
    except Exception as exc:
        _emit({'type': 'error', 'kind': 'runtime', 'message': str(exc)[:500]})
        return 1


if __name__ == '__main__':
    raise SystemExit(main())
