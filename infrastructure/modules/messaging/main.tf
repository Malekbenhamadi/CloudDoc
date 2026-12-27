locals {
  common_tags = merge(var.tags, { Module = "messaging" })
}

resource "aws_sqs_queue" "document_dlq" {
  name                      = "${var.name_prefix}-document-processing-dlq"
  message_retention_seconds = var.message_retention_seconds
  tags                      = merge(local.common_tags, { Queue = "document-processing-dlq" })
}

resource "aws_sqs_queue" "document_processing" {
  name                       = "${var.name_prefix}-document-processing"
  visibility_timeout_seconds = var.document_visibility_timeout_seconds
  message_retention_seconds  = var.message_retention_seconds
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.document_dlq.arn
    maxReceiveCount     = var.document_max_receive_count
  })
  tags = merge(local.common_tags, { Queue = "document-processing" })
}

resource "aws_sqs_queue" "textract_dlq" {
  name                      = "${var.name_prefix}-textract-completion-dlq"
  message_retention_seconds = var.message_retention_seconds
  tags                      = merge(local.common_tags, { Queue = "textract-completion-dlq" })
}

resource "aws_sqs_queue" "textract_completion" {
  name                       = "${var.name_prefix}-textract-completion"
  visibility_timeout_seconds = var.textract_visibility_timeout_seconds
  message_retention_seconds  = var.message_retention_seconds
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.textract_dlq.arn
    maxReceiveCount     = var.textract_max_receive_count
  })
  tags = merge(local.common_tags, { Queue = "textract-completion" })
}

resource "aws_sqs_queue" "processing_status" {
  name                      = "${var.name_prefix}-processing-status"
  message_retention_seconds = var.message_retention_seconds
  tags                      = merge(local.common_tags, { Queue = "processing-status" })
}

resource "aws_sqs_queue" "expense_enrichment" {
  name                      = "${var.name_prefix}-expense-enrichment"
  message_retention_seconds = var.message_retention_seconds
  tags                      = merge(local.common_tags, { Queue = "expense-enrichment" })
}

resource "aws_sqs_queue" "expense_enrichment_status" {
  name                      = "${var.name_prefix}-expense-enrichment-status"
  message_retention_seconds = var.message_retention_seconds
  tags                      = merge(local.common_tags, { Queue = "expense-enrichment-status" })
}

data "aws_iam_policy_document" "document_bucket_publish" {
  statement {
    actions   = ["sqs:SendMessage"]
    resources = [aws_sqs_queue.document_processing.arn]
    principals {
      type        = "Service"
      identifiers = ["s3.amazonaws.com"]
    }
    condition {
      test     = "ArnEquals"
      variable = "aws:SourceArn"
      values   = [var.documents_bucket_arn]
    }
  }
}

resource "aws_sqs_queue_policy" "document_processing" {
  queue_url = aws_sqs_queue.document_processing.id
  policy    = data.aws_iam_policy_document.document_bucket_publish.json
}

resource "aws_s3_bucket_notification" "documents" {
  bucket = var.documents_bucket_id

  queue {
    queue_arn     = aws_sqs_queue.document_processing.arn
    events        = ["s3:ObjectCreated:*"]
    filter_prefix = "companies/"
  }
}

resource "aws_sns_topic" "textract_completion" {
  name = "${var.name_prefix}-textract-completion"
  tags = merge(local.common_tags, { Topic = "textract-completion" })
}

data "aws_iam_policy_document" "textract_publish" {
  statement {
    actions   = ["sqs:SendMessage"]
    resources = [aws_sqs_queue.textract_completion.arn]
    principals {
      type        = "Service"
      identifiers = ["sns.amazonaws.com"]
    }
    condition {
      test     = "ArnEquals"
      variable = "aws:SourceArn"
      values   = [aws_sns_topic.textract_completion.arn]
    }
  }
}

resource "aws_sqs_queue_policy" "textract_completion" {
  queue_url = aws_sqs_queue.textract_completion.id
  policy    = data.aws_iam_policy_document.textract_publish.json
}

resource "aws_sns_topic_subscription" "textract" {
  topic_arn = aws_sns_topic.textract_completion.arn
  protocol  = "sqs"
  endpoint  = aws_sqs_queue.textract_completion.arn
}

data "aws_iam_policy_document" "textract_assume_role" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["textract.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "textract_notifications" {
  name               = "${var.name_prefix}-textract-notifications"
  assume_role_policy = data.aws_iam_policy_document.textract_assume_role.json
  tags               = merge(local.common_tags, { Role = "textract-notifications" })
}

data "aws_iam_policy_document" "textract_notifications" {
  statement {
    actions   = ["sns:Publish"]
    resources = [aws_sns_topic.textract_completion.arn]
  }
}

resource "aws_iam_role_policy" "textract_notifications" {
  name   = "publish-textract-completion"
  role   = aws_iam_role.textract_notifications.id
  policy = data.aws_iam_policy_document.textract_notifications.json
}
