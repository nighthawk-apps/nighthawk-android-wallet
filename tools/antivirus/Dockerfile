FROM clamav/clamav:1.5.5
RUN freshclam
ENTRYPOINT ["clamscan", "--recursive"]
