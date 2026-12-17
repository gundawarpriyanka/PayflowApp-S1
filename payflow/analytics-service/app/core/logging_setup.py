import logging


def configure_logging() -> None:
    root = logging.getLogger()
    if not any(getattr(h, "_payflow", False) for h in root.handlers):
        handler = logging.StreamHandler()
        handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(name)s %(message)s"))
        handler._payflow = True  # type: ignore[attr-defined]
        root.addHandler(handler)
    root.setLevel(logging.INFO)
    # httpx logs full URLs at INFO; keep it quiet (no secrets there, but noisy)
    logging.getLogger("httpx").setLevel(logging.WARNING)
    logging.getLogger("httpx2").setLevel(logging.WARNING)
    logging.getLogger("uvicorn.access").disabled = True  # we log one line per request ourselves
