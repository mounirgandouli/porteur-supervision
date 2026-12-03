# Service IA (BF8) : Python 3.12, FastAPI, scikit-learn. Contexte : backend/ia-service.
FROM python:3.12-slim
WORKDIR /app
ENV PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1
COPY requirements.txt .
RUN --mount=type=cache,target=/root/.cache/pip pip install -r requirements.txt
COPY ia ./ia
# corpus de l'assistant : docs/*.md fournis par le contexte supplémentaire « docs » (voir infra/docker-compose.yml)
COPY --from=docs *.md /app/corpus/
EXPOSE 8088
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=12 \
  CMD python -c "import urllib.request,sys; sys.exit(0 if b'UP' in urllib.request.urlopen('http://localhost:8088/sante').read() else 1)"
CMD ["python", "-m", "ia.main"]
