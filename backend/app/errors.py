"""Domain errors surfaced to clients as Chinese messages."""

from __future__ import annotations


class AppError(Exception):
    def __init__(self, status_code: int, detail: str, code: str = "error"):
        super().__init__(detail)
        self.status_code = status_code
        self.detail = detail
        self.code = code


def bad_request(detail: str, code: str = "bad_request") -> AppError:
    return AppError(400, detail, code)


def unauthorized(detail: str = "登录已失效，请重新登录", code: str = "unauthorized") -> AppError:
    return AppError(401, detail, code)


def forbidden(detail: str, code: str = "forbidden") -> AppError:
    return AppError(403, detail, code)


def not_found(detail: str, code: str = "not_found") -> AppError:
    return AppError(404, detail, code)


def conflict(detail: str, code: str = "conflict") -> AppError:
    return AppError(409, detail, code)
