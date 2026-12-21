FROM python:3.12-slim
WORKDIR /app
COPY stoky_worker ./stoky_worker
ENV PORT=8080
CMD ["python", "-m", "stoky_worker"]
